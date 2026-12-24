package com.vibrancy.android

import java.io.IOException
import org.junit.Assert.*
import org.junit.Test

class OrderedReadsTest {
    @Test fun mixedSizesKeepOrderAndReadOnce() {
        val queue = ArrayDeque((1..7).toList())
        val output = mutableListOf<Int>()
        orderedReads({ queue.removeFirstOrNull() }, { it != 4 }, { it * 2 }) { key, value ->
            assertEquals(key * 2, value)
            output.add(key)
        }
        assertEquals((1..7).toList(), output)
    }

    @Test fun providerFailureAbortsBeforeNextPair() {
        val queue = ArrayDeque(listOf(1, 2, 3))
        val failure = IOException("Pasta indisponível")
        val error = assertThrows(IOException::class.java) {
            orderedReads({ queue.removeFirstOrNull() }, { true },
                { if (it == 2) throw failure else it }) { _, _ -> }
        }
        assertSame(failure, error)
        assertEquals(listOf(3), queue.toList())
    }

    @Test fun failureWaitsForEveryWriteInTheBatch() {
        val completed = java.util.concurrent.ConcurrentHashMap.newKeySet<Int>()
        val failure = IOException("Falha no lote")
        BatchExecutor(3).use { executor ->
            val error = assertThrows(IOException::class.java) {
                executor.map(listOf(1, 2, 3)) { index, item ->
                    if (index == 0) throw failure
                    completed.add(item)
                }
            }
            assertSame(failure, error)
            assertEquals(setOf(2, 3), completed)
        }
    }

    @Test fun directoryQueueExpandsAfterPartialGroup() {
        val queue = ArrayDeque(listOf(0))
        val visited = mutableListOf<Int>()
        orderedReads(4, { queue.removeFirstOrNull() }, { it != 0 }, { it }) { _, value ->
            visited.add(value)
            if (value < 4) queue.addAll(listOf(value * 2 + 1, value * 2 + 2))
        }
        assertEquals((0..8).toList(), visited)
    }
}
