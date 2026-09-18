package main

import (
	"database/sql"
	"errors"
	"fmt"
	"io"
	"net"
	"os"
	"path/filepath"
	"strconv"

	"uuid"

	"github.com/skip2/go-qrcode"
	"github.com/tyler-smith/go-bip39"
	_ "modernc.org/sqlite"
)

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
	const schema = `
CREATE TABLE IF NOT EXISTS settings (
    port INTEGER NOT NULL,
    server_id TEXT NOT NULL
);
CREATE TABLE IF NOT EXISTS registration (
    uuid TEXT PRIMARY KEY,
    description TEXT NOT NULL
);`
	if _, err := database.Exec(schema); err != nil {
		return uuid.Nil(), uuid.Nil(), fmt.Errorf("create database schema: %w", err)
	}

	serverID, err := loadOrCreateServerID(database, port)
	if err != nil {
		return uuid.Nil(), uuid.Nil(), err
	}

	registrationID, err := newUUID()
	if err != nil {
		return uuid.Nil(), uuid.Nil(), fmt.Errorf("create registration uuid: %w", err)
	}
	if _, err := database.Exec(
		"INSERT INTO registration (uuid, description) VALUES (?, ?)",
		registrationID.String(), defaultDescription,
	); err != nil {
		return uuid.Nil(), uuid.Nil(), fmt.Errorf("save registration: %w", err)
	}

	return serverID, registrationID, nil
}

func loadOrCreateServerID(database *sql.DB, port int) (uuid.UUID, error) {
	var serverIDText string
	err := database.QueryRow("SELECT server_id FROM settings LIMIT 1").Scan(&serverIDText)
	switch {
	case err == nil:
		serverID, parseErr := uuid.Parse(serverIDText)
		if parseErr != nil {
			return uuid.Nil(), fmt.Errorf("read server id: %w", parseErr)
		}
		if _, updateErr := database.Exec("UPDATE settings SET port = ?", port); updateErr != nil {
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
	if _, err := database.Exec(
		"INSERT INTO settings (port, server_id) VALUES (?, ?)",
		port, serverID.String(),
	); err != nil {
		return uuid.Nil(), fmt.Errorf("save settings: %w", err)
	}
	return serverID, nil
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
