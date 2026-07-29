package com.inf.farlands.mixin.worldBorder;

import com.inf.farlands.Config;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.LevelReader;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;

@Mixin(LevelReader.class)
public interface LevelReaderMixin {

    @Overwrite
    default int getMinBuildHeight() {
        return Config.worldGenMinY;
    }

    @Overwrite
    default int getMaxLocalRawBrightness(BlockPos pos, int amount) {
        int max = Config.borderAbsoluteMax;
        return pos.getX() >= -max && pos.getZ() >= -max
            && pos.getX() < max && pos.getZ() < max
            ? ((LevelReader) this).getRawBrightness(pos, amount)
            : 15;
    }
}
