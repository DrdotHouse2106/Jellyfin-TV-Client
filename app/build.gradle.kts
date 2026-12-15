plugins {
	alias(libs.plugins.aboutlibraries)
	alias(libs.plugins.android.application)
	alias(libs.plugins.kotlin.compose)
	alias(libs.plugins.kotlin.serialization)
}

// Jellyfin-TV-Client
val TV_CLIENT_APPLICATION_ID = "de.drdothouse.jellyfintv"
val TV_CLIENT_APP_NAME = "Quallenkino"

android {
	namespace = "org.jellyfin.androidtv"
	compileSdk = libs.versions.android.compileSdk.get().toInt()

	defaultConfig {
		minSdk = libs.versions.android.minSdk.get().toInt()
		targetSdk = libs.versions.android.targetSdk.get().toInt()

		// Release version
		// Jellyfin-TV-Client: eigene Paket-ID, damit die App neben der offiziellen App installiert werden kann
		applicationId = TV_CLIENT_APPLICATION_ID
		versionName = project.getVersionName()
		versionCode = getVersionCode(versionName!!)

		// Jellyfin-TV-Client: nur ARM (Fire TV, Android-TV-Sticks) – hält die APK mit libass und FFmpeg klein
		ndk {
			abiFilters += listOf("arm64-v8a", "armeabi-v7a")
		}
	}

	packaging {
		// libass und FFmpeg bringen beide die C++-Laufzeit mit
		jniLibs.pickFirsts += "**/libc++_shared.so"
	}

	buildFeatures {
		buildConfig = true
		viewBinding = true
		compose = true
		resValues = true
	}

	compileOptions {
		isCoreLibraryDesugaringEnabled = true
	}

	signingConfigs {
		val keystoreFile = getProperty("keystore.file")
		val keystorePassword = getProperty("keystore.password")
		val signingKeyAlias = getProperty("signing.key.alias")
		val signingKeyPassword = getProperty("signing.key.password")

		if (keystoreFile != null && keystorePassword != null && signingKeyAlias != null && signingKeyPassword != null) {
			create("release") {
				storeFile = file(keystoreFile)
				storePassword = keystorePassword
				keyAlias = signingKeyAlias
				keyPassword = signingKeyPassword
			}
		}
	}

	dependenciesInfo {
		includeInBundle = false
		includeInApk = false
	}

	buildTypes {
		release {
			isMinifyEnabled = true
			isShrinkResources = true
			proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")

			// Set package names used in various XML files
			resValue("string", "app_id", TV_CLIENT_APPLICATION_ID)
			resValue("string", "app_search_suggest_authority", "${TV_CLIENT_APPLICATION_ID}.content")
			resValue("string", "app_search_suggest_intent_data", "content://${TV_CLIENT_APPLICATION_ID}.content/intent")

			// Set flavored application name
			resValue("string", "app_name", TV_CLIENT_APP_NAME)

			buildConfigField("boolean", "DEVELOPMENT", "false")

			signingConfig = signingConfigs.findByName("release")
		}

		debug {
			// Use different application id to run release and debug at the same time
			applicationIdSuffix = ".debug"

			// Set package names used in various XML files
			resValue("string", "app_id", TV_CLIENT_APPLICATION_ID + applicationIdSuffix)
			resValue("string", "app_search_suggest_authority", "${TV_CLIENT_APPLICATION_ID + applicationIdSuffix}.content")
			resValue("string", "app_search_suggest_intent_data", "content://${TV_CLIENT_APPLICATION_ID + applicationIdSuffix}.content/intent")

			// Set flavored application name
			resValue("string", "app_name", "$TV_CLIENT_APP_NAME Debug")

			buildConfigField("boolean", "DEVELOPMENT", (defaultConfig.versionCode!! < 100).toString())
		}
	}

	// Jellyfin-TV-Client: drei Ausgaben – „github“ mit Selbst-Update aus den GitHub-Releases (quallenkino.apk),
	// „amazon“ und „play“ für die Stores ohne Selbst-Update, ohne REQUEST_INSTALL_PACKAGES und ohne FileProvider
	flavorDimensions += "store"
	productFlavors {
		create("github") {
			dimension = "store"
			isDefault = true
		}
		create("amazon") {
			dimension = "store"
		}
		// Google Play: wie Amazon ohne Selbst-Update, Kauf über Google Play Billing
		create("play") {
			dimension = "store"
		}
	}
	// Store-Fassungen teilen sich das Selbst-Update ohne Funktion
	sourceSets["amazon"].java.srcDir("src/store/java")
	sourceSets["play"].java.srcDir("src/store/java")

	// Jellyfin-TV-Client: eigenes Symbol, Banner und Logo (überschreibt die Jellyfin-Grafiken)
	sourceSets["release"].res.srcDir("src/tvclient/res")
	sourceSets["debug"].res.srcDir("src/tvclient/res")

	lint {
		lintConfig = file("$rootDir/android-lint.xml")
		abortOnError = false
		checkDependencies = true
	}

	testOptions.unitTests.all {
		it.useJUnitPlatform()
	}
}

base.archivesName.set("quallenkino-v${project.getVersionName()}")

tasks.register("versionTxt") {
	val path = layout.buildDirectory.asFile.get().resolve("version.txt")

	doLast {
		val versionString = "v${android.defaultConfig.versionName}=${android.defaultConfig.versionCode}"
		logger.info("Writing [$versionString] to $path")
		path.writeText("$versionString\n")
	}
}

dependencies {
	// Jellyfin
	implementation(projects.design)
	implementation(projects.playback.core)
	implementation(projects.playback.jellyfin)
	implementation(projects.playback.media3.exoplayer)
	implementation(projects.playback.media3.session)

	// Jellyfin-TV-Client: Amazon-Kauf „Entwicklung unterstützen“, nur in der Amazon-Fassung
	"amazonImplementation"(libs.amazon.appstore.sdk)
	"playImplementation"(libs.play.billing)
	implementation(projects.preference)
	implementation(libs.jellyfin.sdk) {
		// Change version if desired
		val sdkVersion = findProperty("sdk.version")?.toString()
		when (sdkVersion) {
			"local" -> version { strictly("latest-SNAPSHOT") }
			"snapshot" -> version { strictly("master-SNAPSHOT") }
			"unstable-snapshot" -> version { strictly("openapi-unstable-SNAPSHOT") }
		}
	}

	// Kotlin
	implementation(libs.kotlinx.coroutines)
	implementation(libs.kotlinx.serialization.json)

	// Android(x)
	implementation(libs.androidx.core)
	implementation(libs.androidx.activity)
	implementation(libs.androidx.activity.compose)
	implementation(libs.androidx.fragment)
	implementation(libs.androidx.fragment.compose)
	implementation(libs.androidx.leanback.core)
	implementation(libs.androidx.leanback.preference)
	implementation(libs.androidx.navigation3.ui)
	implementation(libs.androidx.preference)
	implementation(libs.androidx.appcompat)
	implementation(libs.androidx.tvprovider)
	implementation(libs.androidx.constraintlayout)
	implementation(libs.androidx.recyclerview)
	implementation(libs.androidx.work.runtime)
	implementation(libs.bundles.androidx.lifecycle)
	implementation(libs.androidx.window)
	implementation(libs.androidx.cardview)
	implementation(libs.androidx.startup)
	implementation(libs.bundles.androidx.compose)
	implementation(libs.accompanist.permissions)

	// Dependency Injection
	implementation(libs.bundles.koin)

	// Media players
	implementation(libs.androidx.media3.exoplayer)
	implementation(libs.androidx.media3.datasource.okhttp)
	implementation(libs.androidx.media3.exoplayer.hls)
	implementation(libs.androidx.media3.ui)
	implementation(libs.jellyfin.androidx.media3.ffmpeg.decoder)
	// Jellyfin-TV-Client: ASS/SSA-Untertitel mit allen Effekten (libass)
	implementation(libs.libass.media3)

	// Markdown
	implementation(libs.bundles.markwon)

	// Image utility
	implementation(libs.bundles.coil)

	// Crash Reporting
	implementation(libs.bundles.acra)

	// Licenses
	implementation(libs.aboutlibraries)

	// Logging
	implementation(libs.timber)
	implementation(libs.slf4j.timber)

	// Compatibility (desugaring)
	coreLibraryDesugaring(libs.android.desugar)

	// Testing
	testImplementation(libs.kotest.runner.junit5)
	testImplementation(libs.kotest.assertions)
	testImplementation(libs.mockk)
}
