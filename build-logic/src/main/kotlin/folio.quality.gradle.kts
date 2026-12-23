plugins {
    id("com.diffplug.spotless")
    id("dev.detekt")
}

detekt {
    val moduleBaseline = project.layout.projectDirectory.file("detekt-baseline.xml")
    if (moduleBaseline.asFile.isFile) {
        baseline.set(moduleBaseline)
    }
}

spotless {
    kotlin {
        ktlint()
    }
    kotlinGradle {
        ktlint()
    }
}
