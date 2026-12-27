package dev.modforge.editor

import dev.modforge.tr
import java.io.File

enum class FirstStep(val title: String, val hint: String, val action: String) {
    ITEM(
        tr("Создайте предмет", "Create an item"),
        tr("Проще всего начать с еды: придумайте имя латиницей (например, magic_apple), остальное приложение напишет само.", "Food is the easiest start: pick a name in Latin letters (e.g. magic_apple), and the app writes the rest."),
        tr("Создать еду", "Create food"),
    ),
    TEXTURE(
        tr("Нарисуйте текстуру", "Draw a texture"),
        tr("В редакторе выберите имя под «Не хватает текстур», нарисуйте картинку и сохраните. Без неё предмет будет фиолетово-чёрным.", "In the editor, pick a name under \"Missing textures\", draw an image and save it. Without it the item will be purple and black."),
        tr("Открыть редактор", "Open editor"),
    ),
    RECIPE(
        tr("Добавьте рецепт", "Add a recipe"),
        tr("Расставьте ингредиенты в сетке, а результатом укажите свой предмет.", "Arrange ingredients in the grid and set your item as the result."),
        tr("Сделать рецепт", "Make a recipe"),
    ),
    BUILD(
        tr("Соберите мод", "Build the mod"),
        tr("Сборка идёт на GitHub и в первый раз занимает несколько минут. Если будет ошибка, приложение объяснит её.", "The build runs on GitHub and takes a few minutes the first time. If there's an error, the app will explain it."),
        tr("Собрать", "Build"),
    ),
    PLAY(
        tr("Проверьте в игре", "Test in game"),
        tr("В окне сборки нажмите «В Zalith» или сохраните jar. Затем отметьте шаг здесь.", "In the build window, tap \"Open in Zalith\" or save the jar. Then check off this step here."),
        tr("Открыть сборку", "Open build"),
    ),
}

class FirstModState(val done: Set<FirstStep>, val item: String?, val needsModel: Boolean) {
    val current: FirstStep? get() = FirstStep.values().firstOrNull { it !in done }
}

object FirstMod {
    private val MARK = Regex("""// modforge:([a-z][a-z0-9_]*)""")
    private val REGISTRIES = setOf("ModItems.java", "ModBlocks.java")

    fun state(root: File, modId: String, jarTime: Long?, played: Boolean): FirstModState {
        val registries = File(root, "src/main/java").walkTopDown().filter { it.isFile && it.name in REGISTRIES }.toList()
        val names = registries.flatMap { f -> MARK.findAll(f.readText(Charsets.UTF_8)).map { it.groupValues[1] }.toList() }
            .filter { it != "begin" && it != "end" }
        val assets = File(root, "src/main/resources/assets/$modId")
        fun textured(n: String) = File(assets, "textures/item/$n.png").isFile || File(assets, "textures/block/$n.png").isFile
        fun modelled(n: String) = File(assets, "models/item/$n.json").isFile || File(assets, "models/block/$n.json").isFile

        val done = LinkedHashSet<FirstStep>()
        if (names.isNotEmpty()) done += FirstStep.ITEM
        val ready = names.firstOrNull { textured(it) && modelled(it) }
        if (ready != null) done += FirstStep.TEXTURE
        val item = ready ?: names.firstOrNull()

        val data = File(root, "src/main/resources/data/$modId")
        val recipes = listOf("recipe", "recipes").flatMap { File(data, it).listFiles().orEmpty().toList() }
        if (names.isNotEmpty() && recipes.any { f ->
                f.isFile && f.extension == "json" && f.readText(Charsets.UTF_8).let { t -> names.any { "\"$modId:$it\"" in t } }
            }
        ) done += FirstStep.RECIPE

        val changed = registries.maxOfOrNull { it.lastModified() } ?: 0L
        if (names.isNotEmpty() && jarTime != null && jarTime >= changed) done += FirstStep.BUILD
        if (played && FirstStep.BUILD in done) done += FirstStep.PLAY
        return FirstModState(done, item, needsModel = item != null && !modelled(item))
    }
}
