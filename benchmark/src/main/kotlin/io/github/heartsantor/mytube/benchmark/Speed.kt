package io.github.heartsantor.mytube.benchmark

import androidx.benchmark.macro.BaselineProfileMode
import androidx.benchmark.macro.CompilationMode
import androidx.benchmark.macro.FrameTimingMetric
import androidx.benchmark.macro.StartupMode
import androidx.benchmark.macro.StartupTimingMetric
import androidx.benchmark.macro.junit4.MacrobenchmarkRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** Measures what people notice, on a connected device: ./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest */
@RunWith(AndroidJUnit4::class)
class Speed {
    @get:Rule
    val rule = MacrobenchmarkRule()

    @Test
    fun startWithoutProfile() = start(CompilationMode.None())

    @Test
    fun startWithProfile() = start(CompilationMode.Partial(BaselineProfileMode.Require))

    private fun start(mode: CompilationMode) = rule.measureRepeated(
        packageName = appId,
        metrics = listOf(StartupTimingMetric()),
        compilationMode = mode,
        iterations = 8,
        startupMode = StartupMode.COLD,
        setupBlock = { pressHome() },
    ) { startActivityAndWait() }

    @Test
    fun scrollHome() = rule.measureRepeated(
        packageName = appId,
        metrics = listOf(FrameTimingMetric()),
        compilationMode = CompilationMode.Partial(BaselineProfileMode.Require),
        iterations = 4,
        startupMode = StartupMode.WARM,
        setupBlock = { openHome() },
    ) { scrollList() }
}
