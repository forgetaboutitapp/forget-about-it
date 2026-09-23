package main

import (
	"database/sql"
	"embed"
	"errors"
	"fmt"
	"io"
	"net"
	"os"
	"path/filepath"
	"sort"
	"strconv"
	"strings"

	"uuid"

	"github.com/skip2/go-qrcode"
	"github.com/tyler-smith/go-bip39"
	_ "modernc.org/sqlite"
)

//go:embed registration.sql
var registrationSQL embed.FS

const (
	defaultDescription = "registration"
	databaseFileName   = "forget-about-it.db"
)

func runRegistration(args []string, output io.Writer) error {
	port, location, err := parseRegistrationArgs(args)
	if err != nil {
		return err
	}

	if err := os.MkdirAll(location, 0o755); err != nil {
		return fmt.Errorf("create data directory: %w", err)
	}

	databasePath := filepath.Join(location, databaseFileName)
	database, err := sql.Open("sqlite", databasePath)
	if err != nil {
		return fmt.Errorf("open database: %w", err)
	}
	defer database.Close()

	serverID, registrationID, err := register(database, port)
	if err != nil {
		return err
	}

	localIP, err := discoverLocalIP()
	if err != nil {
		return err
	}

	words, err := bip39.NewMnemonic(registrationID[:])
	if err != nil {
		return fmt.Errorf("encode registration uuid: %w", err)
	}

	address := net.JoinHostPort(localIP, strconv.Itoa(port))
	payload := address + ";" + registrationID.String()
	if err := printRegistration(output, address, words, payload); err != nil {
		return err
	}

	_ = serverID
	return nil
}

func parseRegistrationArgs(args []string) (int, string, error) {
	if len(args) < 1 || len(args) > 2 {
		return 0, "", errors.New("usage: forget register <port> [location]")
	}

	port, err := strconv.Atoi(args[0])
	if err != nil || port < 1 || port > 65535 {
		return 0, "", errors.New("port must be an integer between 1 and 65535")
	}

	location := ""
	if len(args) == 2 {
		location = args[1]
	} else {
		base, err := os.UserConfigDir()
		if err != nil {
			return 0, "", fmt.Errorf("find default data directory: %w", err)
		}
		location = filepath.Join(base, "forget-about-it")
	}

	return port, location, nil
}

func register(database *sql.DB, port int) (uuid.UUID, uuid.UUID, error) {
	if err := applyMigrations(database); err != nil {
		return uuid.Nil(), uuid.Nil(), err
	}

	serverID, err := loadOrCreateServerID(database, port)
	if err != nil {
		return uuid.Nil(), uuid.Nil(), err
	}

	registrationID, err := newUUID()
	if err != nil {
		return uuid.Nil(), uuid.Nil(), fmt.Errorf("create registration uuid: %w", err)
	}
	insertRegistration, err := sqlStatement("statement", "insert_registration")
	if err != nil {
		return uuid.Nil(), uuid.Nil(), err
	}
	if _, err := database.Exec(insertRegistration, registrationID.String(), defaultDescription); err != nil {
		return uuid.Nil(), uuid.Nil(), fmt.Errorf("save registration: %w", err)
	}

	return serverID, registrationID, nil
}

func loadOrCreateServerID(database *sql.DB, port int) (uuid.UUID, error) {
	var serverIDText string
	selectServerID, err := sqlStatement("statement", "select_server_id")
	if err != nil {
		return uuid.Nil(), err
	}
	err = database.QueryRow(selectServerID).Scan(&serverIDText)
	switch {
	case err == nil:
		serverID, parseErr := uuid.Parse(serverIDText)
		if parseErr != nil {
			return uuid.Nil(), fmt.Errorf("read server id: %w", parseErr)
		}
		updateSettingsPort, updateErr := sqlStatement("statement", "update_settings_port")
		if updateErr != nil {
			return uuid.Nil(), updateErr
		}
		if _, updateErr := database.Exec(updateSettingsPort, port); updateErr != nil {
			return uuid.Nil(), fmt.Errorf("update settings: %w", updateErr)
		}
		return serverID, nil
	case !errors.Is(err, sql.ErrNoRows):
		return uuid.Nil(), fmt.Errorf("read settings: %w", err)
	}

	serverID, err := newUUID()
	if err != nil {
		return uuid.Nil(), fmt.Errorf("create server uuid: %w", err)
	}
	insertSettings, err := sqlStatement("statement", "insert_settings")
	if err != nil {
		return uuid.Nil(), err
	}
	if _, err := database.Exec(insertSettings, port, serverID.String()); err != nil {
		return uuid.Nil(), fmt.Errorf("save settings: %w", err)
	}
	return serverID, nil
}

func applyMigrations(database *sql.DB) error {
	migrations, err := sqlMigrations()
	if err != nil {
		return err
	}
	return applyMigrationSet(database, migrations)
}

func applyMigrationSet(database *sql.DB, migrations map[int]string) error {
	versions := make([]int, 0, len(migrations))
	for version := range migrations {
		versions = append(versions, version)
	}
	sort.Ints(versions)

	for _, version := range versions {
		if version == 0 {
			transaction, err := database.Begin()
			if err != nil {
				return fmt.Errorf("begin migration %d: %w", version, err)
			}
			if _, err := transaction.Exec(migrations[version]); err != nil {
				_ = transaction.Rollback()
				return fmt.Errorf("apply migration %d: %w", version, err)
			}
			if err := transaction.Commit(); err != nil {
				return fmt.Errorf("commit migration %d: %w", version, err)
			}
			continue
		}
		applied, err := migrationApplied(database, version)
		if err != nil {
			return fmt.Errorf("check migration %d: %w", version, err)
		}
		if applied {
			continue
		}

		transaction, err := database.Begin()
		if err != nil {
			return fmt.Errorf("begin migration %d: %w", version, err)
		}
		if _, err := transaction.Exec(migrations[version]); err != nil {
			_ = transaction.Rollback()
			return fmt.Errorf("apply migration %d: %w", version, err)
		}
		recordMigration, err := sqlStatement("statement", "record_migration")
		if err != nil {
			_ = transaction.Rollback()
			return err
		}
		if _, err := transaction.Exec(recordMigration, version); err != nil {
			_ = transaction.Rollback()
			return fmt.Errorf("record migration %d: %w", version, err)
		}
		if err := transaction.Commit(); err != nil {
			return fmt.Errorf("commit migration %d: %w", version, err)
		}
	}
	return nil
}

func sqlMigrations() (map[int]string, error) {
	sections, err := sqlSections("migration")
	if err != nil {
		return nil, err
	}
	migrations := make(map[int]string, len(sections))
	for versionText, migration := range sections {
		version, err := strconv.Atoi(versionText)
		if err != nil || version < 0 {
			return nil, fmt.Errorf("invalid migration version %q", versionText)
		}
		migrations[version] = migration
	}
	return migrations, nil
}

func migrationApplied(database *sql.DB, version int) (bool, error) {
	query, err := sqlStatement("statement", "migration_applied")
	if err != nil {
		return false, err
	}
	var result int
	err = database.QueryRow(query, version).Scan(&result)
	switch {
	case err == nil:
		return true, nil
	case errors.Is(err, sql.ErrNoRows):
		return false, nil
	default:
		return false, err
	}
}

func sqlStatement(kind, name string) (string, error) {
	sections, err := sqlSections(kind)
	if err != nil {
		return "", err
	}
	statement, ok := sections[name]
	if !ok {
		return "", fmt.Errorf("SQL %s %q not found", kind, name)
	}
	return statement, nil
}

func sqlSections(kind string) (map[string]string, error) {
	contents, err := registrationSQL.ReadFile("registration.sql")
	if err != nil {
		return nil, fmt.Errorf("read SQL file: %w", err)
	}

	sections := make(map[string]string)
	marker := "-- " + kind + ": "
	for _, section := range strings.Split(string(contents), marker)[1:] {
		lines := strings.SplitN(section, "\n", 2)
		if len(lines) != 2 {
			continue
		}
		name := strings.TrimSpace(lines[0])
		sections[name] = strings.TrimSpace(strings.Split(lines[1], "-- ")[0])
	}
	return sections, nil
}

func newUUID() (uuid.UUID, error) {
	return uuid.NewV4(), nil
}

func discoverLocalIP() (string, error) {
	interfaces, err := net.Interfaces()
	if err != nil {
		return "", fmt.Errorf("list network interfaces: %w", err)
	}

	var fallback string
	for _, networkInterface := range interfaces {
		if networkInterface.Flags&net.FlagUp == 0 || networkInterface.Flags&net.FlagLoopback != 0 {
			continue
		}

		addresses, err := networkInterface.Addrs()
		if err != nil {
			continue
		}
		for _, address := range addresses {
			ip := addressIP(address)
			if ip == nil || ip.IsLoopback() || ip.To4() == nil {
				continue
			}
			if isPrivateIPv4(ip) {
				return ip.String(), nil
			}
			if fallback == "" {
				fallback = ip.String()
			}
		}
	}

	if fallback != "" {
		return fallback, nil
	}
	return "", errors.New("no active local IPv4 address found")
}

func addressIP(address net.Addr) net.IP {
	var ip net.IP
	if ipNet, ok := address.(*net.IPNet); ok {
		ip = ipNet.IP
	}
	if ipAddr, ok := address.(*net.IPAddr); ok {
		ip = ipAddr.IP
	}
	return ip
}

func isPrivateIPv4(ip net.IP) bool {
	privateNetworks := []*net.IPNet{
		{IP: net.ParseIP("10.0.0.0").To4(), Mask: net.CIDRMask(8, 32)},
		{IP: net.ParseIP("172.16.0.0").To4(), Mask: net.CIDRMask(12, 32)},
		{IP: net.ParseIP("192.168.0.0").To4(), Mask: net.CIDRMask(16, 32)},
	}
	for _, network := range privateNetworks {
		if network.Contains(ip) {
			return true
		}
	}
	return false
}

func printRegistration(output io.Writer, address, words, payload string) error {
	code, err := qrcode.New(payload, qrcode.Medium)
	if err != nil {
		return fmt.Errorf("create qr code: %w", err)
	}

	fmt.Fprintf(output, "Local address: %s\n", address)
	fmt.Fprintf(output, "Registration words: %s\n", words)
	fmt.Fprintln(output, "QR code:")
	printQRCode(output, code.Bitmap())
	return nil
}

func printQRCode(output io.Writer, bitmap [][]bool) {
	for row := -1; row < len(bitmap)+1; row += 2 {
		for column := -1; column < len(bitmap[0])+1; column++ {
			top := row >= 0 && row < len(bitmap) && column >= 0 && column < len(bitmap[row]) && bitmap[row][column]
			bottomRow := row + 1
			bottom := bottomRow >= 0 && bottomRow < len(bitmap) && column >= 0 && column < len(bitmap[bottomRow]) && bitmap[bottomRow][column]
			switch {
			case top && bottom:
				fmt.Fprint(output, " ")
			case top:
				fmt.Fprint(output, "▄")
			case bottom:
				fmt.Fprint(output, "▀")
			default:
				fmt.Fprint(output, "█")
			}
		}
		fmt.Fprintln(output)
	}
}
