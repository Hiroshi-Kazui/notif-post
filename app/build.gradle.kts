plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "io.github.hiroshikazui.notifpost"
    compileSdk = 35

    defaultConfig {
        applicationId = "io.github.hiroshikazui.notifpost"
        minSdk = 26
        targetSdk = 35
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "0.1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // 署名鍵はリポジトリに入れない。
    // 環境変数（GitHub ActionsではSecretsから渡す）がそろっていればその鍵で署名し、
    // なければ通常のデバッグ鍵で署名する。
    val keystorePath = System.getenv("NOTIF_POST_KEYSTORE")
    val useFixedKey = keystorePath != null && file(keystorePath).exists()

    signingConfigs {
        if (useFixedKey) {
            create("fixed") {
                storeFile = file(keystorePath!!)
                storePassword = System.getenv("NOTIF_POST_STORE_PASSWORD")
                keyAlias = System.getenv("NOTIF_POST_KEY_ALIAS")
                keyPassword = System.getenv("NOTIF_POST_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        getByName("debug") {
            if (useFixedKey) signingConfig = signingConfigs.getByName("fixed")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}
