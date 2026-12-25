package {{package}};

import com.mojang.logging.LogUtils;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import org.slf4j.Logger;

@Mod({{class_name}}.MOD_ID)
public class {{class_name}} {
    public static final String MOD_ID = "{{mod_id}}";
    public static final Logger LOGGER = LogUtils.getLogger();

    // NeoForge передаёт шину событий мода прямо в конструктор
    public {{class_name}}(IEventBus modEventBus) {
        LOGGER.info("{{mod_name}} загружается (NeoForge {{mc_version}})");
    }
}
