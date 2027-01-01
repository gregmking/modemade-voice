// Records the app's baseline and startup profiles, one pair per skin, on an emulator Gradle manages:
//   ./gradlew :app:generateMaterialReleaseBaselineProfile :app:generateNothingReleaseBaselineProfile :app:generateOneuiReleaseBaselineProfile
// The Baseline profile workflow runs it on GitHub Actions, which can run an emulator.
plugins {
    alias(libs.plugins.android.test)
    alias(libs.plugins.baselineprofile)
    // SDK levels, skins and the emulator: see modemade-ui/build-logic.
    id("modemade.profiles")
}

android {
    namespace = "com.gregmking.modemade.voice.baselineprofile"
}

baselineProfile {
    managedDevices += "profileDevice"
    useConnectedDevices = false
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
