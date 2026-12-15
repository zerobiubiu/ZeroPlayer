import com.android.build.api.variant.ApplicationAndroidComponentsExtension
import com.android.build.api.variant.LibraryAndroidComponentsExtension
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
}

/**
 * AGP 9.5 的内置 Kotlin 使用 KGP 2.2.10，而部分第三方库（如 Coil）会引入
 * 更高版本的 kotlin-stdlib，其元数据版本超出 2.2 编译器可读范围。
 * 统一把 stdlib 固定到编译器版本，避免 "incompatible version of Kotlin" 编译失败。
 */
allprojects {
    configurations.configureEach {
        resolutionStrategy {
            force("org.jetbrains.kotlin:kotlin-stdlib:${libs.versions.kotlin.get()}")
            force("org.jetbrains.kotlin:kotlin-stdlib-common:${libs.versions.kotlin.get()}")
        }
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk7")
        exclude(group = "org.jetbrains.kotlin", module = "kotlin-stdlib-jdk8")
    }
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions.freeCompilerArgs.add("-Xannotation-default-target=param-property")
    }
}

// 覆盖全部含 @HiltViewModel 的模块：KSP 必须为每个 ViewModel 生成 KeyModule 与 BindsModule 两份聚合标记，
// 防止并行编译或损坏的构建缓存静默漏掉 Hilt 绑定。
val requiredHiltViewModels = mapOf(
    ":feature:home" to listOf("com.privateplayer.feature.home.HomeViewModel"),
    ":feature:detail" to listOf("com.privateplayer.feature.detail.MediaDetailViewModel"),
    ":feature:importer" to listOf("com.privateplayer.feature.importer.ImportViewModel"),
    ":feature:player" to listOf("com.privateplayer.feature.player.PlayerViewModel"),
    ":feature:settings" to listOf("com.privateplayer.feature.settings.SettingsViewModel"),
    ":app" to listOf(
        "com.privateplayer.media.AppViewModel",
        "com.privateplayer.media.ExternalIntentViewModel",
        "com.privateplayer.media.FileTransferViewModel",
    ),
)

requiredHiltViewModels.forEach { (projectPath, viewModels) ->
    val targetProject = project(projectPath)
    fun registerGate(variantName: String, producer: String, consumer: String) {
        val markers = viewModels.flatMap { vm ->
            val prefix = "_${vm.replace('.', '_')}_HiltModules"
            listOf("KeyModule", "BindsModule").map { role ->
                "${vm.substringAfterLast('.')}_$role" to
                    targetProject.layout.buildDirectory.file("generated/ksp/$variantName/java/hilt_aggregated_deps/${prefix}_$role.java")
            }
        }
        targetProject.tasks.matching { it.name == producer }.configureEach {
            inputs.property("requiredHiltViewModels", viewModels)
            doLast("verifyHiltViewModelBindings") {
                for ((label, marker) in markers) {
                    val file = marker.get().asFile
                    check(file.isFile && file.length() > 0) { "Hilt 未生成 $label 的注册标记：$file" }
                }
            }
        }
        targetProject.tasks.matching { it.name == consumer }.configureEach {
            markers.forEach { (label, marker) ->
                inputs.file(marker).withPropertyName("hiltViewModel_$label").withPathSensitivity(PathSensitivity.RELATIVE)
            }
        }
    }

    targetProject.pluginManager.withPlugin("com.android.library") {
        targetProject.extensions.getByType<LibraryAndroidComponentsExtension>().onVariants { variant ->
            registerGate(variant.name, variant.computeTaskName("ksp", "Kotlin"), variant.computeTaskName("compile", "Kotlin"))
        }
    }
    targetProject.pluginManager.withPlugin("com.android.application") {
        targetProject.extensions.getByType<ApplicationAndroidComponentsExtension>().onVariants { variant ->
            registerGate(variant.name, variant.computeTaskName("ksp", "Kotlin"), variant.computeTaskName("compile", "Kotlin"))
        }
    }
}
