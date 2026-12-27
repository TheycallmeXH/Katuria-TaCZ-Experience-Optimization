package com.txttext.taczlabs.config;

import com.txttext.taczlabs.config.fileconfig.CompatConfig;
import com.txttext.taczlabs.config.fileconfig.HudConfig;
import com.txttext.taczlabs.config.fileconfig.IndicatorConfig;
import net.minecraftforge.common.ForgeConfigSpec;

/**
 * Initializes all TaCZ:Labs HUD, Indicator, and Compatibility client configuration specs.
 */
public class ClientConfig {
    public static ForgeConfigSpec SPEC;

    public static ForgeConfigSpec init() {
        if (SPEC != null) {
            return SPEC;
        }
        ForgeConfigSpec.Builder client = new ForgeConfigSpec.Builder();
        HudConfig.init(client);
        IndicatorConfig.init(client);
        CompatConfig.init(client);
        SPEC = client.build();
        return SPEC;
    }

    public static void save() {
        if (SPEC != null && SPEC.isLoaded()) {
            try {
                SPEC.save();
            } catch (IllegalStateException ignored) {
            }
        }
    }
}
