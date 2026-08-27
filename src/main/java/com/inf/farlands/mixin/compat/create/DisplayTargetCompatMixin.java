package com.inf.farlands.mixin.compat.create;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.block.entity.BlockEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create 6.0.10 版本绑定，升级即碎。
 *
 * <p>DisplayTarget.reserve 把 display link 位置以 {@code putLong("Line"+n,
 * asLong())} 写进显示目标 BE 的 persistent data（跨存档持久化），读端
 * {@code BlockPos.of(getLong)} 反解——本 mod 3int 哈希跨存档 miss → 位解码
 * 垃圾坐标 → 行预留判定错乱（A3）。
 *
 * <p>修复：写端 "Line"+n 改 BlockPos NBT（三 int），读端三 int 优先、旧
 * long（vanilla 位布局）走 BlockPos.of 位解码 fallback——双格式兼容同
 * ContraptionMixin（A1）。语义与 Create 原实现一致（含 line==0 守卫、
 * DISPLAY_LINK 校验、清理分支）。
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.api.behaviour.display.DisplayTarget")
public abstract class DisplayTargetCompatMixin {

    @Inject(method = "reserve", at = @At("HEAD"), cancellable = true)
    private static void compatReserve(int line, BlockEntity target, DisplayLinkContext context, CallbackInfo ci) {
        if (line == 0) {
            ci.cancel();
            return;
        }
        CompoundTag tag = target.getPersistentData();
        CompoundTag compound = tag.getCompound("DisplayLink");
        compound.put("Line" + line, NbtUtils.writeBlockPos(context.blockEntity()
            .getBlockPos()));
        tag.put("DisplayLink", compound);
        ci.cancel();
    }

    @Inject(method = "isReserved", at = @At("HEAD"), cancellable = true)
    private void compatIsReserved(int line, BlockEntity target, DisplayLinkContext context,
            CallbackInfoReturnable<Boolean> cir) {
        CompoundTag tag = target.getPersistentData();
        CompoundTag compound = tag.getCompound("DisplayLink");

        if (!compound.contains("Line" + line)) {
            cir.setReturnValue(false);
            return;
        }

        BlockPos reserved = readReservedPos(compound, "Line" + line);

        if (!reserved.equals(context.blockEntity()
            .getBlockPos()) && AllBlocks.DISPLAY_LINK.has(target.getLevel()
                .getBlockState(reserved))) {
            cir.setReturnValue(true);
            return;
        }

        compound.remove("Line" + line);
        if (compound.isEmpty()) {
            tag.remove("DisplayLink");
        }
        cir.setReturnValue(false);
    }

    /** 双格式兼容：IntArrayTag（1.21+ writeBlockPos 输出）优先；compound（1.20.4-）次之；long（旧 paletted，vanilla 位布局）走位解码。 */
    private static BlockPos readReservedPos(CompoundTag compound, String key) {
        Tag posTag = compound.get(key);
        if (posTag != null && posTag.getId() == Tag.TAG_INT_ARRAY) {
            int[] arr = ((net.minecraft.nbt.IntArrayTag) posTag).getAsIntArray();
            return new BlockPos(arr[0], arr[1], arr[2]);
        }
        if (posTag != null && posTag.getId() == Tag.TAG_COMPOUND) {
            CompoundTag posC = (CompoundTag) posTag;
            return new BlockPos(posC.getInt("X"), posC.getInt("Y"), posC.getInt("Z"));
        }
        return BlockPos.of(compound.getLong(key));
    }
}
