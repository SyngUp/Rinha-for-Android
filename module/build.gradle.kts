import java.io.FileOutputStream
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    java
}

repositories {
    mavenCentral()
}

val androidSdk = providers.gradleProperty("androidSdk")
    .orElse(providers.environmentVariable("ANDROID_HOME"))
    .orElse(providers.environmentVariable("ANDROID_SDK_ROOT"))
    .orElse(rootProject.layout.projectDirectory.dir(".android-sdk").asFile.absolutePath)

fun parseVersionTuple(raw: String): List<Int> =
    raw.split('.', '-', '_').mapNotNull { it.toIntOrNull() }

fun compareVersionTuples(a: List<Int>, b: List<Int>): Int {
    val maxLen = maxOf(a.size, b.size)
    for (i in 0 until maxLen) {
        val diff = (a.getOrElse(i) { 0 }) - (b.getOrElse(i) { 0 })
        if (diff != 0) return diff
    }
    return 0
}

val androidJar = file("${androidSdk.get()}/platforms")
    .listFiles()
    ?.filter { it.isDirectory && it.name.startsWith("android-") && file("${it.absolutePath}/android.jar").isFile }
    ?.mapNotNull { dir ->
        val ver = parseVersionTuple(dir.name.removePrefix("android-"))
        val major = ver.firstOrNull() ?: return@mapNotNull null
        if (major < 35) return@mapNotNull null
        ver to file("${dir.absolutePath}/android.jar")
    }
    ?.sortedWith { a, b -> compareVersionTuples(b.first, a.first) }
    ?.firstOrNull()
    ?.second
    ?: error("Install Android platform 35+ under ${androidSdk.get()}/platforms/")

val buildToolsDir = file("${androidSdk.get()}/build-tools")
    .listFiles()
    ?.filter { it.isDirectory && file("${it.absolutePath}/lib/d8.jar").isFile }
    ?.mapNotNull { dir ->
        val ver = parseVersionTuple(dir.name)
        val major = ver.firstOrNull() ?: return@mapNotNull null
        if (major < 35) return@mapNotNull null
        ver to dir
    }
    ?.sortedWith { a, b -> compareVersionTuples(b.first, a.first) }
    ?.firstOrNull()
    ?.second
    ?: error("Install Android build-tools 35+ under ${androidSdk.get()}/build-tools/")

val isWindows = System.getProperty("os.name").lowercase().contains("win")
val aapt2Exe = file("${buildToolsDir.absolutePath}/aapt2${if (isWindows) ".exe" else ""}")
val zipalignExe = file("${buildToolsDir.absolutePath}/zipalign${if (isWindows) ".exe" else ""}")
val d8Jar = file("${buildToolsDir.absolutePath}/lib/d8.jar")
val apksignerJar = file("${buildToolsDir.absolutePath}/lib/apksigner.jar")

val moduleProps = Properties().apply {
    file("module.properties").inputStream().use { load(it) }
}
val moduleId = moduleProps.getProperty("moduleId") ?: "dev.rinha.android"
val moduleName = moduleProps.getProperty("moduleName") ?: "Rinha for Android"
val moduleVersionName = moduleProps.getProperty("versionName") ?: "2.0.0"
val moduleVersionCode = (moduleProps.getProperty("versionCode") ?: "200").toLong()
val minSdkVersion = (moduleProps.getProperty("minSdk") ?: "26").toInt()
val targetSdkVersion = (moduleProps.getProperty("targetSdk") ?: "35").toInt()

// Compile-only Legacy Xposed API 82 stub jar (never packaged into DEX/APK).
val xposedStubClassesDir = layout.buildDirectory.dir("stubs/xposed-api-82-classes")
val xposedStubJarFile = layout.buildDirectory.file("stubs/xposed-api-82.jar")

val compileXposedApi82Stub = tasks.register<JavaCompile>("compileXposedApi82Stub") {
    source = fileTree("xposed-api-82-stub") { include("**/*.java") }
    classpath = files(androidJar)
    destinationDirectory.set(xposedStubClassesDir)
    sourceCompatibility = "1.8"
    targetCompatibility = "1.8"
    options.encoding = "UTF-8"
}

val xposedApi82StubJar = tasks.register<Jar>("xposedApi82StubJar") {
    dependsOn(compileXposedApi82Stub)
    from(xposedStubClassesDir)
    archiveFileName.set("xposed-api-82.jar")
    destinationDirectory.set(layout.buildDirectory.dir("stubs"))
}

// Generate ModuleBuildInfo.java from module.properties
val generatedBuildInfoDir = layout.buildDirectory.dir("generated/sources/buildinfo/java")
val generateBuildInfo = tasks.register("generateBuildInfo") {
    inputs.file("module.properties")
    outputs.dir(generatedBuildInfoDir)
    doLast {
        val pkgPath = moduleId.replace('.', '/')
        val outFile = generatedBuildInfoDir.get().file("$pkgPath/ModuleBuildInfo.java").asFile
        outFile.parentFile.mkdirs()
        outFile.writeText(
            """
            package $moduleId;

            public final class ModuleBuildInfo {
                public static final String MODULE_ID = "${moduleId.replace("\"", "\\\"")}";
                public static final String MODULE_NAME = "${moduleName.replace("\"", "\\\"")}";
                public static final String VERSION_NAME = "${moduleVersionName.replace("\"", "\\\"")}";
                public static final long VERSION_CODE = ${moduleVersionCode}L;

                private ModuleBuildInfo() {}
            }
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
    }
}

// Compile Android resources & link res.apk + R.java via aapt2
val apkWorkDir = layout.buildDirectory.dir("apk")
val compiledResZip = layout.buildDirectory.file("apk/compiled-res.zip")
val linkedResApk = layout.buildDirectory.file("apk/res.apk")
val generatedRDir = layout.buildDirectory.dir("generated/sources/r/java")

val compileAndroidRes = tasks.register<Exec>("compileAndroidRes") {
    inputs.dir("src/main/res")
    outputs.file(compiledResZip)
    doFirst {
        apkWorkDir.get().asFile.mkdirs()
    }
    commandLine(
        aapt2Exe.absolutePath,
        "compile",
        "--dir", file("src/main/res").absolutePath,
        "-o", compiledResZip.get().asFile.absolutePath,
    )
}

val linkAndroidRes = tasks.register<Exec>("linkAndroidRes") {
    dependsOn(compileAndroidRes)
    inputs.file(compiledResZip)
    inputs.file("src/main/AndroidManifest.xml")
    inputs.dir("src/main/assets")
    inputs.file("module.properties")
    outputs.file(linkedResApk)
    outputs.dir(generatedRDir)
    doFirst {
        generatedRDir.get().asFile.deleteRecursively()
        generatedRDir.get().asFile.mkdirs()
    }
    commandLine(
        aapt2Exe.absolutePath,
        "link",
        "-I", androidJar.absolutePath,
        "--manifest", file("src/main/AndroidManifest.xml").absolutePath,
        "--java", generatedRDir.get().asFile.absolutePath,
        "--min-sdk-version", minSdkVersion.toString(),
        "--target-sdk-version", targetSdkVersion.toString(),
        "--version-code", moduleVersionCode.toString(),
        "--version-name", moduleVersionName,
        "-A", file("src/main/assets").absolutePath,
        "--auto-add-overlay",
        "-o", linkedResApk.get().asFile.absolutePath,
        compiledResZip.get().asFile.absolutePath,
    )
}

sourceSets.named("main") {
    java.srcDir(generatedBuildInfoDir)
    java.srcDir(generatedRDir)
}

val libxposedAar = configurations.create("libxposedAar")

val extractedLibxposedJar = layout.buildDirectory.file("stubs/libxposed-api-102.jar")
val extractLibxposedApiJar = tasks.register("extractLibxposedApiJar") {
    inputs.files(libxposedAar)
    outputs.file(extractedLibxposedJar)
    doLast {
        val aarFile = libxposedAar.singleFile
        val outJar = extractedLibxposedJar.get().asFile
        outJar.parentFile.mkdirs()
        ZipFile(aarFile).use { zip ->
            val classesEntry = zip.getEntry("classes.jar")
                ?: error("classes.jar not found inside ${aarFile.name}")
            zip.getInputStream(classesEntry).use { input ->
                outJar.outputStream().use { input.copyTo(it) }
            }
        }
    }
}

dependencies {
    libxposedAar("io.github.libxposed:api:102.0.0@aar")
    compileOnly(files(androidJar, xposedStubJarFile, extractedLibxposedJar))
    testCompileOnly(files(androidJar, xposedStubJarFile, extractedLibxposedJar))
}

java {
    sourceCompatibility = JavaVersion.VERSION_1_8
    targetCompatibility = JavaVersion.VERSION_1_8
}

tasks.named<JavaCompile>("compileJava") {
    dependsOn(xposedApi82StubJar, extractLibxposedApiJar, generateBuildInfo, linkAndroidRes)
    options.encoding = "UTF-8"
}

tasks.named<JavaCompile>("compileTestJava") {
    dependsOn(xposedApi82StubJar, extractLibxposedApiJar)
    options.encoding = "UTF-8"
}

val testModuleLogic = tasks.register<JavaExec>("testModuleLogic") {
    dependsOn(tasks.testClasses)
    classpath = sourceSets.named("test").get().runtimeClasspath
    mainClass.set("$moduleId.ModuleLogicSelfTest")
}

tasks.named("check") {
    dependsOn(testModuleLogic)
}

// Dex compiled classes via d8
val dexDir = layout.buildDirectory.dir("dex")
val dex = tasks.register<JavaExec>("dex") {
    dependsOn(tasks.jar, xposedApi82StubJar, extractLibxposedApiJar)
    classpath = files(d8Jar)
    mainClass.set("com.android.tools.r8.D8")
    doFirst {
        dexDir.get().asFile.deleteRecursively()
        dexDir.get().asFile.mkdirs()
        val compileCp = configurations.compileClasspath.get().files
        val argsList = mutableListOf(
            "--release",
            "--min-api", minSdkVersion.toString(),
            "--lib", androidJar.absolutePath,
            "--output", dexDir.get().asFile.absolutePath,
        )
        compileCp.filter { it.isFile && it != androidJar }.forEach { cpFile ->
            argsList.add("--classpath")
            argsList.add(cpFile.absolutePath)
        }
        argsList.add(tasks.jar.get().archiveFile.get().asFile.absolutePath)
        args = argsList
    }
}

// Assemble unsigned APK (res.apk + classes*.dex + META-INF/xposed/* + uncompressed lib/arm64-v8a/librinha.so)
val unsignedApk = layout.buildDirectory.file("apk/unsigned.apk")
val alignedApk = layout.buildDirectory.file("apk/aligned.apk")
val signedApk = layout.buildDirectory.file("dist/rinha-for-android.apk")

fun resolveNativeSo(): File? = listOf(
    file("jniLibs/arm64-v8a/librinha.so"),
    rootProject.file("native/target/aarch64-linux-android/release/librinha.so"),
    rootProject.file("native/target/aarch64-linux-android/debug/librinha.so"),
).firstOrNull { it.isFile }

fun writeZipEntry(zos: ZipOutputStream, name: String, bytes: ByteArray, stored: Boolean) {
    val entry = ZipEntry(name)
    if (stored) {
        entry.method = ZipEntry.STORED
        entry.size = bytes.size.toLong()
        entry.compressedSize = bytes.size.toLong()
        val crc = CRC32()
        crc.update(bytes)
        entry.crc = crc.value
    } else {
        entry.method = ZipEntry.DEFLATED
    }
    zos.putNextEntry(entry)
    zos.write(bytes)
    zos.closeEntry()
}

val assembleUnsignedApk = tasks.register("assembleUnsignedApk") {
    dependsOn(linkAndroidRes, dex)
    inputs.file(linkedResApk)
    inputs.dir(dexDir)
    inputs.dir("src/main/resources/META-INF/xposed")
    inputs.files(providers.provider { resolveNativeSo()?.let { listOf(it) } ?: emptyList() })
    outputs.file(unsignedApk)
    doLast {
        val outFile = unsignedApk.get().asFile
        outFile.parentFile.mkdirs()
        val nativeSo = resolveNativeSo()
        check(nativeSo != null && nativeSo.isFile) {
            "Missing native library librinha.so. Build it with:\n" +
                "  cargo build --manifest-path native/Cargo.toml -p rinha-jni --target aarch64-linux-android --release\n" +
                "or on Windows:\n" +
                "  .\\tools\\module-dev.ps1 build-native"
        }

        val added = mutableSetOf<String>()
        ZipOutputStream(FileOutputStream(outFile)).use { zos ->
            // 1. Copy compiled manifest, resources.arsc (STORED), res/*, assets/* from res.apk
            ZipFile(linkedResApk.get().asFile).use { resZip ->
                val entries = resZip.entries()
                while (entries.hasMoreElements()) {
                    val e = entries.nextElement()
                    if (e.isDirectory || !added.add(e.name)) continue
                    val bytes = resZip.getInputStream(e).use { it.readBytes() }
                    val forceStored = e.name == "resources.arsc" || e.method == ZipEntry.STORED
                    writeZipEntry(zos, e.name, bytes, forceStored)
                }
            }

            // 2. Add classes*.dex
            dexDir.get().asFile.listFiles()
                ?.filter { it.isFile && it.name.endsWith(".dex") }
                ?.sortedBy { it.name }
                ?.forEach { dexFile ->
                    if (added.add(dexFile.name)) {
                        writeZipEntry(zos, dexFile.name, dexFile.readBytes(), stored = false)
                    }
                }

            // 3. Add META-INF/xposed/* (libxposed API 102 metadata)
            val xposedMetaDir = file("src/main/resources/META-INF/xposed")
            xposedMetaDir.listFiles()
                ?.filter { it.isFile }
                ?.sortedBy { it.name }
                ?.forEach { metaFile ->
                    val entryName = "META-INF/xposed/${metaFile.name}"
                    if (added.add(entryName)) {
                        writeZipEntry(zos, entryName, metaFile.readBytes(), stored = false)
                    }
                }

            // 4. Add lib/arm64-v8a/librinha.so UNCOMPRESSED (STORED) for direct dlopen + 16KB alignment
            val soEntryName = "lib/arm64-v8a/librinha.so"
            if (added.add(soEntryName)) {
                writeZipEntry(zos, soEntryName, nativeSo.readBytes(), stored = true)
            }
        }
    }
}

val alignApk = tasks.register<Exec>("alignApk") {
    dependsOn(assembleUnsignedApk)
    inputs.file(unsignedApk)
    outputs.file(alignedApk)
    commandLine(
        zipalignExe.absolutePath,
        "-P", "16",
        "-f",
        "4",
        unsignedApk.get().asFile.absolutePath,
        alignedApk.get().asFile.absolutePath,
    )
}

// Signing configuration: optional keystore.properties / env vars, otherwise auto-generated persistent dev keystore
val keystorePropsFile = listOf(file("keystore.properties"), rootProject.file("keystore.properties"))
    .firstOrNull { it.isFile }
val keystoreProps = Properties().apply {
    if (keystorePropsFile != null && keystorePropsFile.isFile) {
        keystorePropsFile.inputStream().use { load(it) }
    }
}
fun signingOpt(envName: String, propName: String): String? =
    providers.environmentVariable(envName).orNull?.takeIf { it.isNotBlank() }
        ?: keystoreProps.getProperty(propName)?.takeIf { it.isNotBlank() }

val devKeystoreFile = file(".keystore/rinha-dev.jks")

fun resolveKeystoreFile(): File {
    val envStoreFile = providers.environmentVariable("RINHA_RELEASE_STORE_FILE").orNull?.takeIf { it.isNotBlank() }
    if (envStoreFile != null) {
        return file(envStoreFile)
    }
    val propStoreFile = keystoreProps.getProperty("storeFile")?.takeIf { it.isNotBlank() }
    if (propStoreFile != null) {
        val candidate = File(propStoreFile)
        return if (candidate.isAbsolute) candidate else File(keystorePropsFile?.parentFile ?: projectDir, propStoreFile)
    }
    return devKeystoreFile
}

val ensureKeystore = tasks.register("ensureKeystore") {
    outputs.file(devKeystoreFile)
    onlyIf { signingOpt("RINHA_RELEASE_STORE_FILE", "storeFile").isNullOrBlank() && !devKeystoreFile.isFile }
    doLast {
        devKeystoreFile.parentFile.mkdirs()
        val javaHome = System.getProperty("java.home")
        val keytool = file("$javaHome/bin/keytool${if (isWindows) ".exe" else ""}")
        val proc = ProcessBuilder(
            keytool.absolutePath,
            "-genkeypair",
            "-v",
            "-keystore", devKeystoreFile.absolutePath,
            "-storepass", "rinha123456",
            "-keypass", "rinha123456",
            "-alias", "rinha-dev",
            "-keyalg", "RSA",
            "-keysize", "2048",
            "-validity", "10000",
            "-dname", "CN=Rinha Dev, OU=Android, O=SyngUp, C=CN",
        ).redirectErrorStream(true).start()
        val output = proc.inputStream.bufferedReader().readText()
        check(proc.waitFor() == 0) { "keytool failed:\n$output" }
    }
}

val moduleApk = tasks.register<JavaExec>("moduleApk") {
    dependsOn(alignApk, ensureKeystore)
    inputs.file(alignedApk)
    inputs.property("signingStorePath", providers.provider { resolveKeystoreFile().absolutePath })
    outputs.file(signedApk)
    classpath = files(apksignerJar)
    mainClass.set("com.android.apksigner.ApkSignerTool")
    doFirst {
        signedApk.get().asFile.parentFile.mkdirs()
        val ksFile = resolveKeystoreFile()
        check(ksFile.isFile) { "Signing keystore not found: ${ksFile.absolutePath}" }
        val ksPass = signingOpt("RINHA_RELEASE_STORE_PASSWORD", "storePassword") ?: "rinha123456"
        val keyAlias = signingOpt("RINHA_RELEASE_KEY_ALIAS", "keyAlias") ?: "rinha-dev"
        val keyPass = signingOpt("RINHA_RELEASE_KEY_PASSWORD", "keyPassword") ?: ksPass
        args(
            "sign",
            "--ks", ksFile.absolutePath,
            "--ks-pass", "pass:$ksPass",
            "--ks-key-alias", keyAlias,
            "--key-pass", "pass:$keyPass",
            "--v1-signing-enabled", "true",
            "--v2-signing-enabled", "true",
            "--v3-signing-enabled", "true",
            "--out", signedApk.get().asFile.absolutePath,
            alignedApk.get().asFile.absolutePath,
        )
    }
}

tasks.register("verifyModuleApk") {
    dependsOn(moduleApk, testModuleLogic)
    doLast {
        val apkFile = signedApk.get().asFile
        check(apkFile.isFile) { "Missing signed APK: $apkFile" }

        // 1. Verify 16KB page alignment
        val alignCheck = ProcessBuilder(zipalignExe.absolutePath, "-c", "-P", "16", "4", apkFile.absolutePath)
            .redirectErrorStream(true).start()
        val alignOut = alignCheck.inputStream.bufferedReader().readText()
        check(alignCheck.waitFor() == 0) { "zipalign verification failed:\n$alignOut" }

        // 2. Verify APK signature via apksigner
        val javaExe = file("${System.getProperty("java.home")}/bin/java${if (isWindows) ".exe" else ""}")
        val sigCheck = ProcessBuilder(
            javaExe.absolutePath, "-cp", apksignerJar.absolutePath,
            "com.android.apksigner.ApkSignerTool", "verify", "--verbose", "--print-certs", apkFile.absolutePath
        ).redirectErrorStream(true).start()
        val sigOut = sigCheck.inputStream.bufferedReader().readText()
        check(sigCheck.waitFor() == 0) { "apksigner verification failed:\n$sigOut" }
        sigOut.lineSequence()
            .filter { it.contains("certificate DN:") || it.contains("certificate SHA-256 digest:") }
            .forEach { println(it) }

        // 3. Verify APK internal structure
        ZipFile(apkFile).use { zip ->
            val required = listOf(
                "AndroidManifest.xml",
                "resources.arsc",
                "classes.dex",
                "lib/arm64-v8a/librinha.so",
                "META-INF/xposed/module.prop",
                "META-INF/xposed/java_init.list",
                "META-INF/xposed/scope.list",
                "assets/xposed_init",
            )
            for (name in required) {
                check(zip.getEntry(name) != null) { "Missing $name in APK" }
            }
            check(zip.getEntry("resources.arsc").method == ZipEntry.STORED) {
                "resources.arsc must be stored uncompressed (Android 11+ requirement)"
            }
            val soEntry = zip.getEntry("lib/arm64-v8a/librinha.so")
            check(soEntry.method == ZipEntry.STORED) {
                "lib/arm64-v8a/librinha.so must be stored uncompressed"
            }

            val elfHeader = ByteArray(20)
            zip.getInputStream(soEntry).use { it.read(elfHeader) }
            check(
                elfHeader[0] == 0x7F.toByte() &&
                    elfHeader[1] == 'E'.code.toByte() &&
                    elfHeader[2] == 'L'.code.toByte() &&
                    elfHeader[3] == 'F'.code.toByte() &&
                    elfHeader[4] == 2.toByte() &&
                    (elfHeader[18].toInt() and 0xFF) == 0xB7 &&
                    (elfHeader[19].toInt() and 0xFF) == 0x00,
            ) { "lib/arm64-v8a/librinha.so is not a valid arm64-v8a (AArch64) ELF shared library" }

            val dexMagic = ByteArray(4)
            zip.getInputStream(zip.getEntry("classes.dex")).use { it.read(dexMagic) }
            check(String(dexMagic, Charsets.ISO_8859_1) == "dex\n") {
                "classes.dex has invalid DEX magic"
            }
        }
        val digest = MessageDigest.getInstance("SHA-256")
        apkFile.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read <= 0) break
                digest.update(buf, 0, read)
            }
        }
        val apkSha256 = digest.digest().joinToString("") { "%02x".format(it) }
        val certSha256 = Regex("""certificate SHA-256 digest:\s*([0-9a-fA-F]{64})""")
            .find(sigOut)?.groupValues?.get(1)?.lowercase() ?: ""
        val certDn = Regex("""certificate DN:\s*(.+)""")
            .find(sigOut)?.groupValues?.get(1)?.trim() ?: ""
        val metadataFile = layout.buildDirectory.file("dist/build-metadata.properties").get().asFile
        metadataFile.writeText(
            """
            moduleId=$moduleId
            moduleName=$moduleName
            versionName=$moduleVersionName
            versionCode=$moduleVersionCode
            minSdk=$minSdkVersion
            targetSdk=$targetSdkVersion
            abi=arm64-v8a
            apkFileName=${apkFile.name}
            apkSizeBytes=${apkFile.length()}
            apkSha256=$apkSha256
            certSha256=$certSha256
            certDn=$certDn
            """.trimIndent() + "\n",
            Charsets.UTF_8,
        )
        println("Verified standalone Xposed APK: ${apkFile.absolutePath} (${apkFile.length()} bytes, sha256=$apkSha256)")
    }
}
