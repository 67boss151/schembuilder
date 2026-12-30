package dev.quarry.mixin;
import dev.quarry.Quarry;

import net.minecraft.client.MinecraftClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

@Mixin(MinecraftClient.class)
abstract class MiningInput {
    @ModifyVariable(method="handleBlockBreaking",at=@At("HEAD"),argsOnly=true)
    private boolean quarry$holdAttack(boolean pressed){
        return pressed||Quarry.holdAttack();
    }
}

