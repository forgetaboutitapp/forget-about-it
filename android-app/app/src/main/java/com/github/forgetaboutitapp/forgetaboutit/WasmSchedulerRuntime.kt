package com.github.forgetaboutitapp.forgetaboutit

import run.endive.runtime.ExportFunction
import run.endive.runtime.Instance
import run.endive.runtime.ByteBufferMemory
import run.endive.wasm.Parser
import com.forgetaboutit.protobufs.scheduler.v1.FromScheduler
import com.forgetaboutit.protobufs.scheduler.v1.ToScheduler
import java.util.Date

private const val WASM_PAGE_SIZE = 65_536L
private const val UINT_MASK = 0xffff_ffffL

/** An interpreter instance for a downloaded scheduler module. */
internal class WasmSchedulerRuntime private constructor(
    private val instance: Instance
) {
    /** Calls a module's exported function using the WebAssembly numeric ABI. */
    @Synchronized
    fun invoke(exportName: String, vararg arguments: Long): LongArray {
        require(exportName.isNotBlank()) { "Export name must not be empty" }
        val export: ExportFunction = instance.export(exportName)
        return export.apply(*arguments)
    }

    /** Sends a protobuf request, converting the supplied date to Unix seconds for the ABI. */
    @Synchronized
    fun getCards(request: ToScheduler, currentDate: Date): FromScheduler {
        val requestBytes = request.toByteArray()
        val requestPointer = allocate(requestBytes.size)
        var responsePointer: Int? = null
        try {
            instance.memory().write(requestPointer, requestBytes)
            val result = invoke(
                "get-cards",
                requestPointer.toLong(),
                requestBytes.size.toLong(),
                Math.floorDiv(currentDate.time, 1_000L)
            )
            check(result.size == 1) { "get-cards must return one packed pointer/size value" }

            val packed = result.single()
            val returnedPointer = (packed ushr 32).toUInt().toLong()
            val responseSize = (packed and UINT_MASK).toUInt().toLong()
            require(returnedPointer <= Int.MAX_VALUE && responseSize <= Int.MAX_VALUE) {
                "Scheduler response exceeds supported memory limits"
            }
            responsePointer = returnedPointer.toInt()
            checkMemoryRange(responsePointer, responseSize.toInt())
            val responseBytes = instance.memory().readBytes(responsePointer, responseSize.toInt())
            return FromScheduler.parseFrom(responseBytes)
        } finally {
            try {
                responsePointer?.let { invoke("dealloc", it.toLong()) }
            } finally {
                invoke("dealloc", requestPointer.toLong())
            }
        }
    }

    private fun allocate(size: Int): Int {
        val result = invoke("alloc", size.toLong())
        check(result.size == 1) { "alloc must return one pointer" }
        val pointer = result.single().toInt()
        require(pointer >= 0) { "Scheduler returned an invalid pointer" }
        checkMemoryRange(pointer, size)
        return pointer
    }

    private fun checkMemoryRange(pointer: Int, size: Int) {
        require(pointer >= 0 && size >= 0) { "Scheduler returned an invalid memory range" }
        val end = pointer.toLong() + size.toLong()
        val memorySize = instance.memory().pages().toLong() * WASM_PAGE_SIZE
        require(end <= memorySize) { "Scheduler returned a memory range outside linear memory" }
    }

    companion object {
        fun load(wasmBytes: ByteArray): WasmSchedulerRuntime {
            require(wasmBytes.isNotEmpty()) { "Scheduler module is empty" }
            val module = Parser.parse(wasmBytes)
            val instance = Instance.builder(module)
                .withMemoryFactory { limits -> ByteBufferMemory(limits) }
                .build()
            val runtime = WasmSchedulerRuntime(instance)
            runtime.invoke("Init")
            return runtime
        }

        fun loadActive(database: QuestionDatabase): WasmSchedulerRuntime? =
            database.getActiveSchedulerModule()?.let(::load)
    }
}
