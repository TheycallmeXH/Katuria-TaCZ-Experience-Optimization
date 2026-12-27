package com.txttext.taczlabs.mixin.compat.gd656;

import com.google.gson.JsonElement;
import com.txttext.taczlabs.config.fileconfig.CompatConfig;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Optional compatibility mixin gated by {@link com.txttext.taczlabs.mixin.TaCZLabsMixinPlugin}.
 * Allows {@code gd656killicon} kill sounds to continue playing even when the preset's
 * {@code kill_icon/*} element is hidden ({@code "visible": false}).
 */
@Pseudo
@Mixin(targets = "org.mods.gd656killicon.client.sounds.SoundTriggerManager", remap = false)
public abstract class Gd656SoundTriggerManagerMixin {
    @Redirect(
            method = "tryPlaySound(Ljava/lang/String;Ljava/lang/String;IIZZ)V",
            at = @At(
                    value = "INVOKE",
                    target = "Lcom/google/gson/JsonElement;getAsBoolean()Z",
                    ordinal = 0
            ),
            remap = false,
            require = 0
    )
    private static boolean taczlabs$allowSoundWhenKillIconHidden(JsonElement visibleElement) {
        if (CompatConfig.gd656PlaySoundWhenIconHidden.get()) {
            return true;
        }
        return visibleElement.getAsBoolean();
    }
}
