package {{package}};

import com.mojang.logging.LogUtils;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.fml.common.Mod;
import org.slf4j.Logger;

@Mod({{class_name}}.MOD_ID)
public class {{class_name}} {
    public static final String MOD_ID = "{{mod_id}}";
    public static final Logger LOGGER = LogUtils.getLogger();

    public {{class_name}}() {
        // Подписчики событий на игровой шине (@SubscribeEvent) регистрируются через этот вызов
        MinecraftForge.EVENT_BUS.register(this);
        LOGGER.info("{{mod_name}} загружается (Forge {{mc_version}})");
    }
}
