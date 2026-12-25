package dev.modforge.generator

import dev.modforge.data.Mc
import java.io.File

data class SnippetCtx(
    val loaderId: String,
    val mcVersion: String,
    val mappingId: String?,
    val modId: String,
    val packageName: String,
) {
    val fabricLike get() = loaderId == "fabric" || loaderId == "quilt"
    val yarn get() = fabricLike && mappingId != "mojmap"
    val atLeast121 get() = Mc.compare(mcVersion, "1.21") >= 0
    val isNeo get() = loaderId == "neoforge"
    val isForge get() = loaderId == "forge"
}

data class Snippet(
    val id: String,
    val title: String,
    val category: String,
    val body: String,
    val imports: List<String> = emptyList(),
    val note: String = "",
    val user: Boolean = false,
)

object SnippetLibrary {
    const val CAT_MIXIN = "Mixin"
    const val CAT_EVENTS = "События"
    const val CAT_CODE = "Код"
    const val CAT_USER = "Мои"

    val CATEGORIES = listOf(CAT_MIXIN, CAT_EVENTS, CAT_CODE, CAT_USER)

    private const val M = "org.spongepowered.asm.mixin."
    private const val CB = "org.spongepowered.asm.mixin.injection.callback."

    private fun s(id: String, title: String, cat: String, body: String, imports: List<String> = emptyList(), note: String = "") =
        Snippet(id, title, cat, body.trimIndent().trim('\n'), imports, note)

    fun builtin(c: SnippetCtx): List<Snippet> = mixin() + events(c) + code(c)

    private fun mixin(): List<Snippet> = listOf(
        s("mx_class", "Класс миксина", SnippetLibrary.CAT_MIXIN, """
            @Mixin({{cursor}}.class)
            public abstract class ExampleMixin {
            }
        """, listOf(M + "Mixin"), "Не забудьте записать класс в {{mod_id}}.mixins.json (меню «Создать… → Шаблоны Mixin» делает это сам)"),
        s("mx_head", "@Inject: начало метода", CAT_MIXIN, """
            @Inject(method = "{{cursor}}", at = @At("HEAD"))
            private void {{mod_id}}${'$'}onHead(CallbackInfo ci) {
            }
        """, listOf(M + "injection.Inject", M + "injection.At", CB + "CallbackInfo"), "Параметры метода перечисляются перед CallbackInfo"),
        s("mx_return", "@Inject: конец метода", CAT_MIXIN, """
            @Inject(method = "{{cursor}}", at = @At("RETURN"))
            private void {{mod_id}}${'$'}onReturn(CallbackInfo ci) {
            }
        """, listOf(M + "injection.Inject", M + "injection.At", CB + "CallbackInfo")),
        s("mx_cancel", "@Inject: отмена метода (void)", CAT_MIXIN, """
            @Inject(method = "{{cursor}}", at = @At("HEAD"), cancellable = true)
            private void {{mod_id}}${'$'}onCancel(CallbackInfo ci) {
                ci.cancel();
            }
        """, listOf(M + "injection.Inject", M + "injection.At", CB + "CallbackInfo")),
        s("mx_cancel_ret", "@Inject: подмена результата", CAT_MIXIN, """
            @Inject(method = "{{cursor}}", at = @At("HEAD"), cancellable = true)
            private void {{mod_id}}${'$'}onResult(CallbackInfoReturnable<Boolean> cir) {
                cir.setReturnValue(false);
            }
        """, listOf(M + "injection.Inject", M + "injection.At", CB + "CallbackInfoReturnable"), "Тип в <...> — упакованный тип результата метода (Integer вместо int)"),
        s("mx_modvar", "@ModifyVariable: аргумент", CAT_MIXIN, """
            @ModifyVariable(method = "{{cursor}}", at = @At("HEAD"), argsOnly = true, ordinal = 0)
            private int {{mod_id}}${'$'}modifyArg(int value) {
                return value;
            }
        """, listOf(M + "injection.ModifyVariable", M + "injection.At"), "ordinal — номер аргумента среди аргументов этого же типа"),
        s("mx_modarg", "@ModifyArg: аргумент вызова", CAT_MIXIN, """
            @ModifyArg(method = "{{cursor}}", at = @At(value = "INVOKE", target = ""), index = 0)
            private int {{mod_id}}${'$'}modifyCallArg(int value) {
                return value;
            }
        """, listOf(M + "injection.ModifyArg", M + "injection.At"), "В target нужен дескриптор вызываемого метода: Lпакет/Класс;имя(...)V"),
        s("mx_modconst", "@ModifyConstant: число в коде", CAT_MIXIN, """
            @ModifyConstant(method = "{{cursor}}", constant = @Constant(intValue = 0))
            private int {{mod_id}}${'$'}modifyConstant(int value) {
                return value;
            }
        """, listOf(M + "injection.ModifyConstant", M + "injection.Constant")),
        s("mx_redirect", "@Redirect: подмена вызова", CAT_MIXIN, """
            @Redirect(method = "{{cursor}}", at = @At(value = "INVOKE", target = ""))
            private void {{mod_id}}${'$'}redirect() {
            }
        """, listOf(M + "injection.Redirect", M + "injection.At"), "Первым параметром идёт объект, у которого вызывается метод; остальные — аргументы вызова"),
        s("mx_shadow_field", "@Shadow: поле", CAT_MIXIN, """
            @Shadow
            private int {{cursor}}field;
        """, listOf(M + "Shadow"), "Имя и тип поля должны совпадать с полем целевого класса"),
        s("mx_shadow_method", "@Shadow: метод", CAT_MIXIN, """
            @Shadow
            protected abstract void {{cursor}}method();
        """, listOf(M + "Shadow")),
        s("mx_unique", "@Unique: своё поле", CAT_MIXIN, """
            @Unique
            private int {{mod_id}}${'$'}{{cursor}}counter;
        """, listOf(M + "Unique"), "Поле добавляется в целевой класс; префикс с id мода защищает от конфликтов имён"),
        s("mx_accessor", "Интерфейс @Accessor", CAT_MIXIN, """
            @Mixin({{cursor}}.class)
            public interface ExampleAccessor {
                @Accessor("field")
                int {{mod_id}}${'$'}getField();

                @Accessor("field")
                void {{mod_id}}${'$'}setField(int value);
            }
        """, listOf(M + "Mixin", M + "gen.Accessor"), "Вызов: ((ExampleAccessor) (Object) объект).{{mod_id}}${'$'}getField()"),
        s("mx_invoker", "Интерфейс @Invoker", CAT_MIXIN, """
            @Mixin({{cursor}}.class)
            public interface ExampleInvoker {
                @Invoker("method")
                void {{mod_id}}${'$'}callMethod();
            }
        """, listOf(M + "Mixin", M + "gen.Invoker")),
        s("mx_overwrite", "@Overwrite: заменить метод целиком", CAT_MIXIN, """
            @Overwrite
            public void {{cursor}}method() {
            }
        """, listOf(M + "Overwrite"), "Последнее средство: два мода с @Overwrite на один метод конфликтуют. Лучше @Inject или @Redirect"),
    )

    private fun events(c: SnippetCtx): List<Snippet> {
        val out = ArrayList<Snippet>()
        val cmd = if (c.yarn) "CommandManager" else "Commands"
        val cmdImport = if (c.yarn) "net.minecraft.server.command.CommandManager" else "net.minecraft.commands.Commands"
        val textImport = if (c.yarn) "net.minecraft.text.Text" else "net.minecraft.network.chat.Component"
        val text = if (c.yarn) "Text" else "Component"
        val feedback = if (c.yarn) "sendFeedback" else "sendSuccess"
        when {
            c.fabricLike -> {
                val r = if (c.yarn) "ActionResult" else "InteractionResult"
                val rImport = if (c.yarn) "net.minecraft.util.ActionResult" else "net.minecraft.world.InteractionResult"
                out += s("ev_server_start", "Сервер запущен", CAT_EVENTS, """
                    ServerLifecycleEvents.SERVER_STARTED.register(server -> {
                        {{cursor}}
                    });
                """, listOf("net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents"), "Внутри onInitialize()")
                out += s("ev_server_tick", "Тик сервера", CAT_EVENTS, """
                    ServerTickEvents.END_SERVER_TICK.register(server -> {
                        {{cursor}}
                    });
                """, listOf("net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents"), "Внутри onInitialize()")
                out += s("ev_client_tick", "Тик клиента", CAT_EVENTS, """
                    ClientTickEvents.END_CLIENT_TICK.register(client -> {
                        {{cursor}}
                    });
                """, listOf("net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents"), "Только в клиентском классе мода (onInitializeClient)")
                out += s("ev_join", "Игрок зашёл на сервер", CAT_EVENTS, """
                    ServerPlayConnectionEvents.JOIN.register((handler, sender, server) -> {
                        {{cursor}}
                    });
                """, listOf("net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents"), "Внутри onInitialize()")
                out += s("ev_use_block", "Правый клик по блоку", CAT_EVENTS, """
                    UseBlockCallback.EVENT.register((player, world, hand, hitResult) -> {
                        {{cursor}}
                        return $r.PASS;
                    });
                """, listOf("net.fabricmc.fabric.api.event.player.UseBlockCallback", rImport), "Внутри onInitialize()")
                val commandCode = listOf(
                    "CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) -> {",
                    "    dispatcher.register($cmd.literal(\"{{cursor}}command\")",
                    "            .executes(context -> {",
                    "                context.getSource().$feedback(() -> $text.literal(\"Готово\"), false);",
                    "                return 1;",
                    "            }));",
                    "});",
                ).joinToString("\n")
                out += s("ev_command", "Команда", CAT_EVENTS, commandCode, listOf("net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback", cmdImport, textImport), "Внутри onInitialize()")
            }
            c.isNeo || c.isForge -> {
                val pkg = if (c.isNeo) "net.neoforged.neoforge" else "net.minecraftforge"
                val bus7 = c.isForge && Mc.compare(c.mcVersion, "1.21.6") >= 0
                val subscribe = when {
                    c.isNeo -> "net.neoforged.bus.api.SubscribeEvent"
                    bus7 -> "net.minecraftforge.eventbus.api.listener.SubscribeEvent"
                    else -> "net.minecraftforge.eventbus.api.SubscribeEvent"
                }

                val newAnno = c.isNeo && c.atLeast121
                val annoImport = when {
                    newAnno -> "net.neoforged.fml.common.EventBusSubscriber"
                    c.isNeo -> "net.neoforged.fml.common.Mod"
                    else -> "net.minecraftforge.fml.common.Mod"
                }
                val anno = if (newAnno) "@EventBusSubscriber(modid = \"{{mod_id}}\")" else "@Mod.EventBusSubscriber(modid = \"{{mod_id}}\")"
                val unsafeNeoTick = c.isNeo && Mc.compare(c.mcVersion, "1.20.5") >= 0 && !c.atLeast121

                out += s("ev_join", "Игрок зашёл в мир", CAT_EVENTS, """
                    $anno
                    public class ExampleEvents {
                        @SubscribeEvent
                        public static void onPlayerLoggedIn(PlayerEvent.PlayerLoggedInEvent event) {
                            {{cursor}}
                        }
                    }
                """, listOf(annoImport, subscribe, "$pkg.event.entity.player.PlayerEvent"), "Отдельный класс; подписчик с @SubscribeEvent должен быть static")
                out += s("ev_server_start", "Сервер запускается", CAT_EVENTS, """
                    $anno
                    public class ExampleEvents {
                        @SubscribeEvent
                        public static void onServerStarting(ServerStartingEvent event) {
                            {{cursor}}
                        }
                    }
                """, listOf(annoImport, subscribe, "$pkg.event.server.ServerStartingEvent"))
                out += s("ev_command", "Команда", CAT_EVENTS, """
                    $anno
                    public class ExampleCommands {
                        @SubscribeEvent
                        public static void onRegisterCommands(RegisterCommandsEvent event) {
                            event.getDispatcher().register(Commands.literal("{{cursor}}command")
                                    .executes(context -> {
                                        context.getSource().sendSuccess(() -> Component.literal("Готово"), false);
                                        return 1;
                                    }));
                        }
                    }
                """, listOf(annoImport, subscribe, "$pkg.event.RegisterCommandsEvent", "net.minecraft.commands.Commands", "net.minecraft.network.chat.Component"))
                if (!unsafeNeoTick) {
                    if (c.isNeo && c.atLeast121) {
                        out += s("ev_server_tick", "Тик сервера", CAT_EVENTS, """
                            $anno
                            public class ExampleTicks {
                                @SubscribeEvent
                                public static void onServerTick(ServerTickEvent.Post event) {
                                    {{cursor}}
                                }
                            }
                        """, listOf(annoImport, subscribe, "net.neoforged.neoforge.event.tick.ServerTickEvent"))
                    } else if (bus7) {
                        out += s("ev_server_tick", "Тик сервера", CAT_EVENTS, """
                            $anno
                            public class ExampleTicks {
                                @SubscribeEvent
                                public static void onServerTick(TickEvent.ServerTickEvent.Post event) {
                                    {{cursor}}
                                }
                            }
                        """, listOf(annoImport, subscribe, "$pkg.event.TickEvent"))
                    } else {
                        out += s("ev_server_tick", "Тик сервера", CAT_EVENTS, """
                            $anno
                            public class ExampleTicks {
                                @SubscribeEvent
                                public static void onServerTick(TickEvent.ServerTickEvent event) {
                                    if (event.phase == TickEvent.Phase.END) {
                                        {{cursor}}
                                    }
                                }
                            }
                        """, listOf(annoImport, subscribe, "$pkg.event.TickEvent"))
                    }
                }
            }
        }
        return out
    }

    private fun code(c: SnippetCtx): List<Snippet> {
        val out = ArrayList<Snippet>()
        if (c.fabricLike) {
            out += s("cd_logger", "Логгер", CAT_CODE, """
                private static final Logger LOGGER = LoggerFactory.getLogger("{{mod_id}}");
            """, listOf("org.slf4j.Logger", "org.slf4j.LoggerFactory"))
        } else {
            out += s("cd_logger", "Логгер", CAT_CODE, """
                private static final Logger LOGGER = LogUtils.getLogger();
            """, listOf("org.slf4j.Logger", "com.mojang.logging.LogUtils"))
        }

        val mojId = Mc.idClass(c.mcVersion)
        val idClass = if (c.yarn) "Identifier" else mojId
        val idImport = if (c.yarn) "net.minecraft.util.Identifier" else "net.minecraft.resources.$mojId"
        val idCall = when {
            c.yarn && c.atLeast121 -> "Identifier.of(\"{{mod_id}}\", \"{{cursor}}name\")"
            c.yarn -> "new Identifier(\"{{mod_id}}\", \"{{cursor}}name\")"
            c.atLeast121 -> "$mojId.fromNamespaceAndPath(\"{{mod_id}}\", \"{{cursor}}name\")"
            else -> "new ResourceLocation(\"{{mod_id}}\", \"{{cursor}}name\")"
        }
        out += s("cd_id", "Идентификатор мода", CAT_CODE, idCall, listOf(idImport), "Тип: $idClass")

        val msg = when {
            c.yarn -> "player.sendMessage(Text.literal(\"{{cursor}}\"), false);"
            Mc.isYearBased(c.mcVersion) -> "player.sendSystemMessage(Component.literal(\"{{cursor}}\"));"
            else -> "player.displayClientMessage(Component.literal(\"{{cursor}}\"), false);"
        }
        out += s("cd_message", "Сообщение игроку", CAT_CODE, msg, listOf(if (c.yarn) "net.minecraft.text.Text" else "net.minecraft.network.chat.Component"), "Нужна переменная player")

        out += s("cd_try", "Обернуть выделенное в try/catch", CAT_CODE, """
            try {
                {{selection}}
            } catch (Exception e) {
                {{cursor}}
            }
        """, note = "Сначала выделите код")
        return out
    }

    class Resolved(val text: String, val cursor: Int)

    fun fill(body: String, c: SnippetCtx): String =
        body.replace("{{mod_id}}", c.modId).replace("{{package}}", c.packageName)

    fun resolve(body: String, c: SnippetCtx, indent: String, selection: String): Resolved {
        val lines = fill(body, c).split('\n')
        val sb = StringBuilder()
        var cursor = -1
        lines.forEachIndexed { i, raw ->
            val lead = raw.takeWhile { it == ' ' || it == '\t' }
            val trimmed = raw.trim()
            val lineIndent = if (i == 0) "" else indent
            if (i > 0) sb.append('\n')
            if (trimmed == "{{selection}}") {
                val sel = dedent(selection)
                if (sel.isEmpty()) {
                    sb.append(lineIndent).append(lead)
                } else {
                    sel.split('\n').forEachIndexed { k, l ->
                        if (k > 0) sb.append('\n')
                        if (l.isNotEmpty()) sb.append(lineIndent).append(lead).append(l)
                    }
                }
                return@forEachIndexed
            }
            val withSel = raw.replace("{{selection}}", selection.trim())
            val pos = withSel.indexOf("{{cursor}}")
            sb.append(lineIndent)
            if (pos >= 0) {
                sb.append(withSel, 0, pos)
                if (cursor < 0) cursor = sb.length
                sb.append(withSel.substring(pos).replaceFirst("{{cursor}}", "").replace("{{cursor}}", ""))
            } else {
                sb.append(withSel)
            }
        }
        return Resolved(sb.toString(), if (cursor < 0) sb.length else cursor)
    }

    private fun dedent(s: String): String {
        val lines = s.trim('\n').split('\n')
        val min = lines.filter { it.isNotBlank() }.minOfOrNull { l -> l.takeWhile { it == ' ' || it == '\t' }.length } ?: 0
        return lines.joinToString("\n") { if (it.length >= min) it.substring(min) else it.trimStart() }.trimEnd()
    }

    fun insert(
        text: String,
        selStart: Int,
        selEnd: Int,
        snippet: Snippet,
        c: SnippetCtx,
        importEdit: (String, String) -> Pair<Int, String>?,
    ): dev.modforge.editor.Edit {
        var a = minOf(selStart, selEnd).coerceIn(0, text.length)
        var b = maxOf(selStart, selEnd).coerceIn(0, text.length)
        val lineStart = text.lastIndexOf('\n', a - 1) + 1
        val indent = text.substring(lineStart).takeWhile { it == ' ' || it == '\t' }

        if (a == b && a < lineStart + indent.length) { a = lineStart + indent.length; b = a }
        val startsLine = text.substring(lineStart, a).isBlank()

        val selected = (if (startsLine) text.substring(lineStart, a) else "") + text.substring(a, b)
        val r = resolve(snippet.body, c, indent, selected)
        var inserted = r.text
        val restBlank = text.substring(b).substringBefore('\n').isBlank()

        if (startsLine && !restBlank && inserted.contains('\n')) inserted += "\n" + indent
        var out = text.substring(0, a) + inserted + text.substring(b)
        var cursor = a + r.cursor
        for (fqn in snippet.imports.distinct()) {
            val e = importEdit(out, fqn) ?: continue
            out = out.substring(0, e.first) + e.second + out.substring(e.first)
            if (e.first <= cursor) cursor += e.second.length
        }
        return dev.modforge.editor.Edit(out, cursor)
    }
}

class SnippetStore(private val file: File) {
    companion object {
        const val MAX = 200
        private val IMPORT = Regex("""^\s*import\s+([A-Za-z_][\w.]*)\s*;\s*$""")

        fun checkTitle(t: String): String? = when {
            t.isBlank() -> "Введите название"
            t.length > 60 -> "Название не длиннее 60 символов"
            else -> null
        }

        fun checkBody(b: String): String? = when {
            b.isBlank() -> "Текст пуст"
            b.length > 20000 -> "Текст не длиннее 20000 символов"
            else -> null
        }

        fun split(raw: String): Pair<List<String>, String> {
            val lines = raw.replace("\r\n", "\n").split('\n')
            val imports = ArrayList<String>()
            var i = 0
            while (i < lines.size) {
                val m = IMPORT.matchEntire(lines[i])
                if (m != null) imports += m.groupValues[1]
                else if (lines[i].isBlank() && imports.isNotEmpty()) {   }
                else break
                i++
            }
            return imports to lines.drop(i).joinToString("\n").trim('\n')
        }
    }

    fun load(): List<Snippet> {
        if (!file.isFile) return emptyList()
        return try {
            @Suppress("UNCHECKED_CAST")
            val root = JsonParse.parse(file.readText(Charsets.UTF_8).removePrefix("\uFEFF")) as? Map<String, Any?> ?: return emptyList()
            val list = root["snippets"] as? List<*> ?: return emptyList()
            list.mapNotNull { e ->
                val m = e as? Map<*, *> ?: return@mapNotNull null
                val id = m["id"] as? String ?: return@mapNotNull null
                val title = m["title"] as? String ?: return@mapNotNull null
                val body = m["body"] as? String ?: return@mapNotNull null
                val imports = (m["imports"] as? List<*>)?.filterIsInstance<String>().orEmpty()
                Snippet(id, title, SnippetLibrary.CAT_USER, body, imports, user = true)
            }
        } catch (e: Exception) {
            emptyList()
        }
    }

    private fun write(list: List<Snippet>) {
        val root = linkedMapOf<String, Any?>(
            "snippets" to list.map {
                linkedMapOf<String, Any?>("id" to it.id, "title" to it.title, "body" to it.body, "imports" to it.imports)
            },
        )
        file.parentFile?.mkdirs()
        val tmp = File(file.parentFile, file.name + ".tmp")
        tmp.writeText(Json.pretty(root) + "\n", Charsets.UTF_8)
        if (!tmp.renameTo(file)) {
            file.writeText(tmp.readText(Charsets.UTF_8), Charsets.UTF_8)
            tmp.delete()
        }
    }

    fun add(title: String, rawBody: String, now: Long = System.currentTimeMillis()): String? {
        checkTitle(title.trim())?.let { return it }
        val (imports, body) = split(rawBody)
        checkBody(body)?.let { return it }
        val list = load()
        if (list.size >= MAX) return "Своих сниппетов уже $MAX"
        if (list.any { it.title.equals(title.trim(), ignoreCase = true) }) return "Сниппет с таким названием уже есть"
        write(list + Snippet("u$now", title.trim(), SnippetLibrary.CAT_USER, body, imports, user = true))
        return null
    }

    fun delete(id: String) {
        val list = load()
        if (list.any { it.id == id }) write(list.filter { it.id != id })
    }
}
