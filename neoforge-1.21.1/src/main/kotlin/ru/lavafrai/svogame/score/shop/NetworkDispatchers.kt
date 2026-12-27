package ru.lavafrai.svogame.score.shop

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import java.util.concurrent.ExecutorService
import java.util.concurrent.atomic.AtomicInteger

object NetworkDispatchers {
    private val modClassLoader = NetworkDispatchers::class.java.classLoader
    private val poolSize = (Runtime.getRuntime().availableProcessors() * 2)
        .coerceAtLeast(8)
        .coerceAtMost(32)
    private val threadCounter = AtomicInteger(1)
    val executor: ExecutorService = Executors.newFixedThreadPool(poolSize) { task ->
        Thread(
            {
                val previousClassLoader = Thread.currentThread().contextClassLoader
                Thread.currentThread().contextClassLoader = modClassLoader
                try {
                    task.run()
                } finally {
                    Thread.currentThread().contextClassLoader = previousClassLoader
                }
            },
            "svoshop-network-${threadCounter.getAndIncrement()}",
        ).apply {
            isDaemon = true
            contextClassLoader = modClassLoader
        }
    }

    val dispatcher: CoroutineDispatcher = executor.asCoroutineDispatcher()
    val scope: CoroutineScope = CoroutineScope(SupervisorJob() + dispatcher)
}
