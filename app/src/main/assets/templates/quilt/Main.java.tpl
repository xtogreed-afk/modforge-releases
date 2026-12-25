package {{package}};

import org.quiltmc.loader.api.ModContainer;
import org.quiltmc.qsl.base.api.entrypoint.ModInitializer;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class {{class_name}} implements ModInitializer {
    public static final String MOD_ID = "{{mod_id}}";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize(ModContainer mod) {
        // Здесь регистрируются предметы, блоки, события
        LOGGER.info("{{mod_name}} загружается (Quilt {{mc_version}})");
    }
}
