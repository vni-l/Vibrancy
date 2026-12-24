package com.vibrancy.android

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException
import java.util.concurrent.Executors

/** Só retorna depois que todas as operações terminarem, inclusive em caso de falha.
 * Os auxiliares não podem adquirir o lock da árvore nem alterar o inventário. */
internal class BatchExecutor(private val width: Int) : java.io.Closeable {
    private val pool = lazy { Executors.newFixedThreadPool(width) }

    fun <K, V> map(items: List<K>, operation: (Int, K) -> V): List<V> {
        require(items.size <= width)
        if (items.size <= 1) return items.map { operation(0, it) }
        val tasks = items.mapIndexed { index, item ->
            CompletableFuture.supplyAsync({ operation(index, item) }, pool.value)
        }
        try {
            CompletableFuture.allOf(*tasks.toTypedArray()).join()
            return tasks.map { it.join() }
        } catch (e: CompletionException) {
            throw e.cause ?: e
        }
    }

    override fun close() {
        if (pool.isInitialized()) pool.value.shutdown()
    }
}

internal fun <K, V> orderedReads(
    next: () -> K?,
    parallel: (K) -> Boolean,
    read: (K) -> V,
    consume: (K, V) -> Unit,
) = orderedReads(2, next, parallel, read, consume)

internal fun <K, V> orderedReads(
    width: Int,
    next: () -> K?,
    parallel: (K) -> Boolean,
    read: (K) -> V,
    consume: (K, V) -> Unit,
) {
    BatchExecutor(width).use { executor ->
        var pending = next()
        while (true) {
            val first = pending ?: break
            val group = mutableListOf(first)
            pending = null
            if (parallel(first)) while (group.size < width) {
                val item = next() ?: break
                if (!parallel(item)) {
                    pending = item
                    break
                }
                group.add(item)
            }
            val values = executor.map(group) { _, key -> read(key) }
            group.forEachIndexed { index, key -> consume(key, values[index]) }
            if (pending == null) pending = next()
        }
    }
}
