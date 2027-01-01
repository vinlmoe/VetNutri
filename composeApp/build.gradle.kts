import org.jetbrains.compose.desktop.application.dsl.AotMode
import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.ExperimentalWasmDsl
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.gradle.jvm.tasks.Jar
import java.util.Properties

// Clés jsonbin : local.properties (ignoré par git), sinon variables d'environnement (CI).
val localProps = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use(::load)
}
fun secret(propriete: String, variable: String): String =
    localProps.getProperty(propriete) ?: System.getenv(variable) ?: ""
val jsonbinCreateKey = secret("jsonbin.create.key", "JSONBIN_CREATE_KEY")
val jsonbinReadKey = secret("jsonbin.read.key", "JSONBIN_READ_KEY")

// Version affichée par Android et par les paquets de bureau ; lue aussi par compile_and_sign_macos.sh.
val versionApp = "3.4.4"
val desktopMainClass = "fr.vetbrain.vetnutri_mp.MainKt"

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.kotlinxSerialization)
    alias(libs.plugins.composeCompiler)
}

kotlin {
    // Source set intermédiaire « local » : code des applications installées (Room, SQLite,
    // fichiers, moteur de synchronisation), partagé par Android, iOS et desktop. commonMain n'a
    // que les annotations Room (entités, DAO) pour compiler aussi la version web (wasmJs),
    // entièrement en ligne.
    @OptIn(ExperimentalKotlinGradlePluginApi::class)
    applyDefaultHierarchyTemplate {
        common {
            group("local") {
                // « mobile » : téléphones et tablettes, sans dossier de fichiers visible ni ancienne version à reprendre.
                group("mobile") {
                    withAndroidTarget()
                    group("ios") { withIos() }
                }
                // « jvmAndroid » : code qui s'appuie sur la bibliothèque standard de Java.
                group("jvmAndroid") {
                    withAndroidTarget()
                    withJvm()
                }
            }
            // « documents » : valeurs, tableaux et graphiques à mettre dans Word, PowerPoint, LaTeX ou R
            // (bureau : reliés au document ; web : copiés), absents des applications mobiles.
            group("documents") {
                withJvm()
                withWasmJs()
            }
        }
    }

    // Classes expect/actual : signalées « bêta » à chaque usage par le compilateur
    compilerOptions { freeCompilerArgs.add("-Xexpect-actual-classes") }

    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_11)
            freeCompilerArgs.addAll(
                "-jvm-default=no-compatibility",
                "-Xno-param-assertions",
                "-Xno-call-assertions",
                "-Xno-receiver-assertions"
            )
        }
    }

    listOf(iosArm64(), iosSimulatorArm64()).forEach { iosTarget ->
        iosTarget.binaries.framework {
            baseName = "ComposeApp"
            isStatic = true
            linkerOpts.add("-lsqlite3")
            binaryOption("bundleId", "fr.vetbrain.vetnutri")
        }
        // Phases d'optimisation les plus gourmandes en mémoire, désactivées pour l'édition de liens Release.
        iosTarget.compilerOptions {
            freeCompilerArgs.add(
                "-Xdisable-phases=DevirtualizationAnalysis,DCEPhase,StaticInitializersOptimization," +
                    "RemoveRedundantCallsToStaticInitializersPhase"
            )
        }
    }

    jvm("desktop")

    // Version web : site statique (index.html, .js, .wasm) servi à côté de l'API PHP.
    @OptIn(ExperimentalWasmDsl::class)
    wasmJs {
        outputModuleName.set("vetnutri")
        // Types d'échange avec JavaScript (JsAny…) : encore expérimentaux, utilisés dans tout wasmJsMain
        compilerOptions { optIn.add("kotlin.js.ExperimentalWasmJsInterop") }
        browser {
            commonWebpackConfig { outputFileName = "vetnutri.js" }
        }
        binaries.executable()
    }

    sourceSets {
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.ktor.client.android)
            // Transitive de Compose, fixée à une version alignée sur les pages mémoire de 16 Ko.
            implementation(libs.androidx.graphics.path)
        }

        commonMain.dependencies {
            implementation(libs.koalaPlot.core)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.compose.components.resources)
            implementation(libs.androidx.lifecycle.viewmodel)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.okio)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.kotlinx.datetime)
            implementation(libs.ktor.client.core)
            // Annotations Room seulement (publiées aussi en wasmJs) : entités, DAO et dépôts sont
            // communs ; la version web les sert depuis l'espace en ligne (EnLigne/DaosEnLigne).
            implementation(libs.androidx.room.common)
        }

        // Applications installées seulement (voir applyDefaultHierarchyTemplate) : Room et SQLite
        // n'existent pas en wasmJs.
        getByName("localMain") {
            dependencies {
                implementation(libs.androidx.room.runtime)
                implementation(libs.androidx.sqlite.bundled)
            }
        }

        getByName("wasmJsMain") {
            dependencies {
                implementation(libs.ktor.client.js)
                // Le Retour du navigateur ferme d'abord le dialogue ou le menu ouvert (RetourSysteme.wasmJs.kt)
                implementation(libs.androidx.navigationevent.compose)
            }
        }

        getByName("desktopMain") {
            dependencies {
                // Compose publie un seul artefact desktop pour tous les systèmes (Skiko compris) ;
                // l'empaquetage retire les binaires des autres systèmes.
                implementation(libs.kotlinx.coroutines.swing)

                implementation(libs.xerial.sqlite.jdbc)
                implementation(libs.openhtmltopdf.core)
                implementation(libs.openhtmltopdf.pdfbox)
                implementation(libs.openhtmltopdf.svg.support)
                implementation(libs.ktor.client.okhttp)
                implementation(libs.slf4j.simple)
            }
        }

        getByName("mobileMain") {
            // Lecture des codes QR par l'appareil photo
            dependencies { implementation(libs.qr.kit) }
        }

        getByName("iosMain") {
            dependencies { implementation(libs.ktor.client.darwin) }
        }

        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }

        getByName("androidUnitTest") {
            dependencies { implementation(libs.junit) }
        }

        getByName("desktopTest") {
            dependencies {
                // Second encodeur, auquel CodeQrTest compare le nôtre
                implementation(libs.qrcode.kotlin)
                implementation(libs.compose.ui.test.junit4)
                implementation(libs.junit)
            }
        }
    }
}

// Génère AppSecretsGenerated.kt dans build/ (ignoré par git) depuis local.properties.
// Dans localMain (applications installées) et jamais dans commonMain : commonMain est aussi compilé
// pour la version web, dont le .wasm est public (les clés jsonbin y seraient lisibles par tous).
val generateSecrets = tasks.register("generateSecrets") {
    val outputDir = layout.buildDirectory.dir("generated/secrets/localMain/fr/vetbrain/vetnutri_mp/Utils")
    outputs.dir(outputDir)
    inputs.property("createKey", jsonbinCreateKey)
    inputs.property("readKey", jsonbinReadKey)
    doLast {
        fun escapeKotlinString(value: String): String =
            value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("$", "\\$")
                .replace("\n", "\\n")
                .replace("\r", "\\r")

        val escapedCreateKey = escapeKotlinString(jsonbinCreateKey)
        val escapedReadKey = escapeKotlinString(jsonbinReadKey)

        outputDir.get().asFile.mkdirs()
        File(outputDir.get().asFile, "AppSecretsGenerated.kt").writeText(
            """
            package fr.vetbrain.vetnutri_mp.Utils

            internal const val JSONBIN_CREATE_KEY_VALUE: String = "$escapedCreateKey"
            internal const val JSONBIN_READ_KEY_VALUE: String   = "$escapedReadKey"
            """.trimIndent()
        )
    }
}
kotlin.sourceSets["localMain"].kotlin
    .srcDir(generateSecrets.map { it.outputs.files })

// ---------------------------------------------------------------------------
// Données initiales et traductions : source unique dans src/commonMain/resources.
// Le projet Xcode les y prend directement ; Android les lit dans ses assets, produits ici au build.
// ---------------------------------------------------------------------------
val commonResourcesDir = layout.projectDirectory.dir("src/commonMain/resources")
val initialDataFile = commonResourcesDir.file("data/vetnutri_export_init.json")
val initialDataAndroidAssetsDir = layout.buildDirectory.dir("generated/initialDataAssets").get().asFile

val syncInitialDataAndroidAssets = tasks.register<Sync>("syncInitialDataAndroidAssets") {
    from(initialDataFile) { into("data") }
    from(commonResourcesDir) { include("strings_*.json") }
    into(initialDataAndroidAssetsDir)
}

tasks.matching {
    it.name == "preBuild" || (it.name.startsWith("merge") && it.name.endsWith("Assets")) ||
        (it.name.startsWith("lint") && it.name != "lint")
}.configureEach { dependsOn(syncInitialDataAndroidAssets) }

// ---------------------------------------------------------------------------
// Version web (wasmJs) : site statique à poser à côté de l'API (server/README.md, « Version web »).
// Seules les traductions sont servies : les données initiales (20 Mo) restent hors du site
// (la version web lit la base partagée du serveur).
// ./gradlew :composeApp:siteWeb → composeApp/build/siteWeb/
// ---------------------------------------------------------------------------
tasks.named<ProcessResources>("wasmJsProcessResources") {
    exclude("data/**")
}

// Politique de sécurité du site (même texte que server/public/.htaccess, sans frame-ancestors que
// la balise meta ne prend pas) : posée aussi dans la page, elle reste active si l'hébergement
// n'envoie pas l'en-tête (mod_headers absent, autre serveur). Seulement dans le site construit :
// le serveur de développement de webpack en a besoin d'une plus large.
val cspSiteWeb = "default-src 'self'; script-src 'self' 'wasm-unsafe-eval'; style-src 'self' 'unsafe-inline'; " +
    "img-src 'self' data: blob:; font-src 'self' data:; connect-src 'self' https://fonts.gstatic.com; " +
    "object-src 'none'; base-uri 'none'; form-action 'none'"

// Safari 27.2 : webpack réécrit skiko.mjs par le chargeur webpack/skiko-sans-appel-terminal.cjs
// (branché par webpack.config.d/skiko-safari.js). Le chargeur est une entrée de la tâche : le
// modifier relance l'assemblage.
tasks.matching { it.name.startsWith("wasmJsBrowser") && it.name.endsWith("Webpack") }.configureEach {
    inputs.file(layout.projectDirectory.file("webpack/skiko-sans-appel-terminal.cjs"))
}

tasks.register<Sync>("siteWeb") {
    group = "vetnutri"
    description = "Construit la version web (wasmJs, production) dans composeApp/build/siteWeb."
    from(tasks.named("wasmJsBrowserDistribution")) { exclude("**/*.map") }
    // Guide d'utilisation : docs/ reste la source unique (adresses de PagesLegales.guide).
    from(rootProject.layout.projectDirectory.dir("docs/guide_utilisateur")) {
        include("guide_utilisateur.pdf", "user_guide_en.pdf")
        rename("guide_utilisateur.pdf", "guide-utilisateur.pdf")
        rename("user_guide_en.pdf", "user-guide.pdf")
    }
    into(layout.buildDirectory.dir("siteWeb"))
    val csp = cspSiteWeb
    inputs.property("csp", csp)
    filesMatching("index.html") {
        filter { ligne ->
            ligne.replace("<!-- csp-site -->", "<meta http-equiv=\"Content-Security-Policy\" content=\"$csp\">")
        }
    }
    // Garde-fou : aucune clé jsonbin dans un fichier du site (le .wasm est public). Les clés ne
    // sont compilées que pour les applications installées (localMain) ; si une modification les
    // ramenait dans le code commun, la construction du site échoue ici.
    val cles = listOf(jsonbinCreateKey, jsonbinReadKey).filter { it.length >= 8 }
    val dossierSite = layout.buildDirectory.dir("siteWeb")
    doLast {
        dossierSite.get().asFile.walkTopDown().filter { it.isFile }.forEach { fichier ->
            // Latin-1 : un octet par caractère, donc une recherche exacte aussi dans le .wasm.
            val contenu = fichier.readText(Charsets.ISO_8859_1)
            if (cles.any { it in contenu }) {
                throw GradleException("Une clé jsonbin figure dans ${fichier.name} : le site ne doit contenir aucun secret.")
            }
        }
    }
}

/** Outil en ligne de commande de l'application de bureau, lancé depuis Gradle. */
fun JavaExec.outilBureau(classe: String) {
    dependsOn("desktopJar")
    mainClass.set(classe)
    classpath = files(
        tasks.named<Jar>("desktopJar").flatMap { it.archiveFile },
        configurations.getByName("desktopRuntimeClasspath")
    )
}

/** Outil d'export : lit les données initiales et écrit dans [sortie], ses deux arguments. */
fun JavaExec.outilExport(classe: String, sortie: Provider<File>) {
    outilBureau(classe)
    jvmArgs("-Dfile.encoding=UTF-8", "-Dstdout.encoding=UTF-8")
    // Valeur locale : la lambda ne capture pas le script (cache de configuration).
    val source = initialDataFile.asFile
    inputs.file(source)
    argumentProviders.add(CommandLineArgumentProvider { listOf(source.absolutePath, sortie.get().absolutePath) })
}

// Lignes Room du catalogue partagé (format des tables, pour la base du serveur) :
// ./gradlew :composeApp:exportCatalogRows [-Psortie=<chemin, relatif à la racine du dépôt>]
tasks.register<JavaExec>("exportCatalogRows") {
    group = "vetnutri"
    description = "Importe vetnutri_export_init.json dans une base Room temporaire et en exporte les lignes du catalogue."
    val racine = rootProject.layout.projectDirectory
    val sortie = providers.gradleProperty("sortie")
        .map { racine.file(it).asFile }
        .orElse(layout.buildDirectory.file("catalog/catalog-rows.json").map { it.asFile })
    outilExport("fr.vetbrain.vetnutri_mp.Outils.ExportLignesCatalogueKt", sortie)
    outputs.file(sortie)
}

// Données de référence du paquet R vetnutriR (dictionnaires, base d'exemple, résultats attendus) :
// ./gradlew :composeApp:exportPaquetR, puis commiter vetnutriR/inst/extdata.
tasks.register<JavaExec>("exportPaquetR") {
    group = "vetnutri"
    description = "Écrit les dictionnaires, la base d'exemple et les résultats attendus du paquet R vetnutriR."
    val dossier = rootProject.layout.projectDirectory.dir("vetnutriR/inst/extdata").asFile
    outilExport("fr.vetbrain.vetnutri_mp.Outils.ExportPaquetRKt", provider { dossier })
    // Des fichiers écrits à la main peuvent vivre dans ce dossier : pas de sortie déclarée.
    outputs.upToDateWhen { false }
}

android {
    namespace = "fr.vetbrain.vetnutri_mp"
    // Compose Multiplatform 1.13 exige compileSdk 37.1 (niveau d'API mineur).
    compileSdk {
        version = release(libs.versions.android.compileSdk.get().toInt()) {
            minorApiLevel = libs.versions.android.compileSdkMinor.get().toInt()
        }
    }

    buildFeatures {
        buildConfig = true
    }

    sourceSets["main"].manifest.srcFile("src/androidMain/AndroidManifest.xml")
    sourceSets["main"].res.srcDirs("src/androidMain/res")
    sourceSets["main"].assets.srcDirs(initialDataAndroidAssetsDir)

    defaultConfig {
        applicationId = "fr.vetbrain.vetnutri_mp"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 344
        versionName = versionApp

        // armeabi-v7a et x86_64 servent aux Chromebooks ; x86 (32 bits) est exclu.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64") }
    }

    // Pages mémoire de 16 Ko (Android 15+, exigées par Google Play) : AGP aligne lui-même les bibliothèques
    // non compressées. https://developer.android.com/guide/practices/page-sizes?hl=fr
    packaging.jniLibs {
        useLegacyPackaging = false
        keepDebugSymbols += "**/*.so"
        // Alignée sur 4 Ko seulement, et facultative : son appelant a un repli en Kotlin.
        excludes += "**/libimage_processing_util_jni.so"
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

compose.desktop {
    application {
        mainClass = desktopMainClass

        // Java réserve sa compilation la plus poussée, la moitié du calcul d'un démarrage, aux méthodes cinq fois plus
        // sollicitées que par défaut : les calculs longs (formulation, multi-rations) gardent leur vitesse.
        jvmArgs(
            "-XX:Tier4InvocationThreshold=25000",
            "-XX:Tier4MinInvocationThreshold=3000",
            "-XX:Tier4CompileThreshold=75000",
            "-XX:Tier4BackEdgeThreshold=200000"
        )

        buildTypes.release {
            proguard { isEnabled.set(false) }
            // Archive des classes du démarrage, faite à l'empaquetage en lançant l'application (LancementDEssai) :
            // il faut un écran, ou xvfb-run. Seules les tâches « Release » en profitent (packageReleaseDmg…).
            aot { mode = AotMode.AppCdsPrebuild }
        }

        nativeDistributions {
            targetFormats(TargetFormat.Dmg, TargetFormat.Exe, TargetFormat.Deb)
            modules(
                "java.instrument",
                "java.management",
                "java.naming",
                "java.sql",
                "jdk.unsupported",
                "jdk.xml.dom"
            )
            // Compose 1.13 retire par défaut les polices du JRE embarqué : on les garde, comme avant
            // la montée de version (export PDF et boîtes Swing sans dépendre des polices du système).
            stripJreFonts = false
            packageName = "VetNutriMP"
            packageVersion = versionApp
            description = "Application de nutrition vétérinaire multiplateforme"
            copyright = "© 2026 VetBrain"
            vendor = "VetBrain"

            // Signature et notarisation : compile_and_sign_macos.sh, après l'empaquetage.
            macOS {
                iconFile.set(project.file("src/desktopMain/resources/icon.icns"))
                bundleID = "fr.vetbrain.vetnutri_mp"
            }
            windows {
                iconFile.set(project.file("src/desktopMain/resources/icon.ico"))
                menuGroup = "VetNutriMP"
                upgradeUuid = "18159995-d967-4cd2-8885-77BFA97CFA9F"
            }
            linux { iconFile.set(project.file("src/desktopMain/resources/icon.png")) }
        }
    }
}

dependencies {
    listOf("kspAndroid", "kspIosSimulatorArm64", "kspIosArm64", "kspDesktop")
        .forEach { add(it, libs.androidx.room.compiler) }
}

room { schemaDirectory("$projectDir/schemas") }

// Sur le bureau, le Dispatchers.Main d'Android masquerait celui de Swing.
configurations.configureEach {
    if (name.contains("desktop", ignoreCase = true)) {
        exclude(group = "org.jetbrains.kotlinx", module = "kotlinx-coroutines-android")
    }
}
// Une dépendance qui tire une kotlin-stdlib d'une autre version que le compilateur est un simple
// avertissement sur JVM, mais une erreur en Kotlin/Wasm (« The version of the Kotlin/Wasm standard
// library differs from the version of the compiler ») : la bibliothèque standard des configurations
// wasmJs suit la version du compilateur.
val versionKotlin = libs.versions.kotlin.get()
configurations.configureEach {
    if (name.startsWith("wasmJs")) {
        resolutionStrategy.eachDependency {
            if (requested.group == "org.jetbrains.kotlin" && requested.name.startsWith("kotlin-stdlib")) {
                useVersion(versionKotlin)
            }
        }
    }
}

// Exécutable Windows en un seul fichier par GraalVM Native Image (expérimental) :
// docs/guide_windows_single_file_graalvm.md.
val nativeImageConfigDir = layout.buildDirectory.dir("native-image/config")

tasks.register<JavaExec>("runDesktopWithNativeAgent") {
    group = "native image"
    description = "Lance l'app desktop avec l'agent Native Image pour générer la config de réflexion/JNI."
    outilBureau(desktopMainClass)
    jvmArgs("-agentlib:native-image-agent=config-output-dir=${nativeImageConfigDir.get().asFile.absolutePath}")
}

tasks.register<Exec>("buildWindowsNativeImage") {
    group = "native image"
    description = "Construit un exe Windows single-file via GraalVM native-image (expérimental)."
    dependsOn("desktopJar")
    val surWindows = providers.systemProperty("os.name").map { it.contains("windows", ignoreCase = true) }
    onlyIf("Windows seulement") { surWindows.getOrElse(false) }

    doFirst {
        val outputDir = layout.buildDirectory.dir("native/native-image").get().asFile.apply { mkdirs() }
        val desktopJar = tasks.named<Jar>("desktopJar").get().archiveFile.get().asFile
        val runtimeFiles = configurations.getByName("desktopRuntimeClasspath").resolve()
        val configDir = nativeImageConfigDir.get().asFile
        if (!configDir.exists()) {
            logger.lifecycle("Aucune config dans ${configDir.absolutePath} : lancer d'abord runDesktopWithNativeAgent.")
        }
        commandLine(
            buildList {
                add("native-image")
                if (configDir.exists()) add("-H:ConfigurationFileDirectories=${configDir.absolutePath}")
                add("--no-fallback")
                add("--enable-url-protocols=http,https")
                add("-H:+AddAllCharsets")
                add("-H:+ReportExceptionStackTraces")
                add("-Dfile.encoding=UTF-8")
                add("-cp")
                add((listOf(desktopJar) + runtimeFiles).joinToString(";") { it.absolutePath })
                add(desktopMainClass)
                add(outputDir.resolve("VetNutriMP.exe").absolutePath)
            }
        )
    }
}
