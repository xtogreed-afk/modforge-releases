plugins {
    id '{{loom_plugin}}' version "${loom_version}"
    id 'maven-publish'
}

version = project.mod_version
group = project.maven_group

base {
    archivesName = project.archives_base_name
}

repositories {
    // Сторонние зависимости подключаются здесь
}

dependencies {
    minecraft "com.mojang:minecraft:${project.minecraft_version}"
    {{mappings_gradle}}
    {{fabric_dep}} "net.fabricmc:fabric-loader:${project.loader_version}"
    {{fabric_dep}} "net.fabricmc.fabric-api:fabric-api:${project.fabric_version}"
}

processResources {
    filteringCharset = 'UTF-8'
    inputs.property "version", project.version
    filesMatching("fabric.mod.json") {
        expand "version": inputs.properties.version
    }
}

tasks.withType(JavaCompile).configureEach {
    it.options.encoding = 'UTF-8'
    it.options.release = {{java_version}}
}

java {
    withSourcesJar()
    sourceCompatibility = JavaVersion.VERSION_{{java_version}}
    targetCompatibility = JavaVersion.VERSION_{{java_version}}
}
