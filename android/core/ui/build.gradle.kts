plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "org.duzgun.eksiengelplus.ui"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlin { jvmToolchain(17) }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    // api, not implementation: the screens name SwipeRefreshLayout in their own
    // layouts and code, so the class has to be on their compile classpath too.
    api(libs.androidx.swiperefreshlayout)
    testImplementation(libs.junit)
    testImplementation(libs.truth)
}
