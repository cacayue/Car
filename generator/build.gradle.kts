plugins { kotlin("jvm"); application }
dependencies { implementation(project(":engine")) }
application { mainClass.set("com.cacayue.car.PreviewKt") }
tasks.named<JavaExec>("run") { workingDir = rootDir }
tasks.register<JavaExec>("admit") {
    classpath = sourceSets.main.get().runtimeClasspath
    mainClass.set(application.mainClass)
    workingDir = rootDir
    args("admit")
}
