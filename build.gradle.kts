plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
}

/*
 * Keep build output outside the project tree.
 *
 * This project lives inside a OneDrive-synced folder, and the sync client holds
 * handles on freshly written files. That intermittently breaks Gradle's
 * delete-before-write steps:
 *
 *   Unable to delete file '...\intermediates\compile_r_class_jar\...\R.jar'
 *   Failed to delete some children. This might happen because a process has
 *   files open or has its working directory set in the target directory.
 *
 * Building into the OS temp directory avoids the contention entirely and is
 * noticeably faster on a synced volume. Override with -PsiratBuildRoot=... if a
 * persistent location is wanted.
 */
val buildRoot: File = run {
    val override = providers.gradleProperty("siratBuildRoot").orNull
    if (!override.isNullOrBlank()) File(override)
    else File(System.getProperty("java.io.tmpdir"), "sirat-companion-build")
}

subprojects {
    layout.buildDirectory.set(File(buildRoot, project.name))
}
