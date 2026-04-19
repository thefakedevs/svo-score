package ru.lavafrai.svogame.score.shop

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicInteger

object NetworkDispatchers {
    private val poolSize = (Runtime.getRuntime().availableProcessors() * 2)
        .coerceAtLeast(8)
        .coerceAtMost(32)
    private val threadCounter = AtomicInteger(1)
    val executor: ExecutorService = Executors.newFixedThreadPool(poolSize) { task ->
        Thread(task, "svoshop-network-${threadCounter.getAndIncrement()}").apply {
            isDaemon = true
        }
    }

    val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
}
