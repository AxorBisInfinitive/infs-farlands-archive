package com.inf.farlands.mixin.compat.create;

import com.simibubi.create.content.contraptions.AssemblyException;

import java.lang.reflect.Field;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create 6.0.10 版本绑定，升级即碎。
 *
 * <p>AssemblyException.write/read 把装配失败位置以 {@code putLong("Position",
 * asLong())} 存进 contraption 相关 BE（bearing/gantry/cartAssembler/
 * linearActuator）的 persistent data（跨存档持久化），读端 {@code
 * BlockPos.of(getLong)} 反解——本 mod 3int 哈希跨存档 miss → 位解码垃圾坐标
 * → 装配失败位置提示错乱（A4，纯诊断显示）。
 *
 * <p>修复：写端 "Position" 改 BlockPos NBT（三 int），读端三 int 优先、旧
 * long（vanilla 位布局）走 BlockPos.of 位解码 fallback——双格式兼容同
 * ContraptionMixin（A1）。语义与 Create 原实现一致（null 守卫、无 Position
 * 跳过）。position 字段 private，读端反射写入。
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.AssemblyException")
public abstract class AssemblyExceptionCompatMixin {

    private static final Field F_POSITION;

    static {
        try {
            F_POSITION = AssemblyException.class.getDeclaredField("position");
            F_POSITION.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Inject(method = "write", at = @At("HEAD"), cancellable = true)
    private static void compatWrite(CompoundTag compound, HolderLookup.Provider registries,
            AssemblyException exception, CallbackInfo ci) {
        if (exception == null) {
            ci.cancel();
            return;
        }
        CompoundTag nbt = new CompoundTag();
        nbt.putString("Component", Component.Serializer.toJson(exception.component, registries));
        if (exception.hasPosition()) {
            nbt.put("Position", NbtUtils.writeBlockPos(exception.getPosition()));
        }
        compound.put("LastException", nbt);
        ci.cancel();
    }

    @Inject(method = "read", at = @At("HEAD"), cancellable = true)
    private static void compatRead(CompoundTag compound, HolderLookup.Provider registries,
            CallbackInfoReturnable<AssemblyException> cir) {
        if (!compound.contains("LastException")) {
            cir.setReturnValue(null);
            return;
        }

        CompoundTag nbt = compound.getCompound("LastException");
        String string = nbt.getString("Component");
        AssemblyException exception = new AssemblyException(Component.Serializer.fromJson(string, registries));
        if (nbt.contains("Position")) {
            Tag posTag = nbt.get("Position");
            BlockPos pos;
            if (posTag != null && posTag.getId() == Tag.TAG_INT_ARRAY) {
                // 1.21+ BlockPos NBT 格式：NbtUtils.writeBlockPos 输出 [I;x,y,z]
                int[] arr = ((net.minecraft.nbt.IntArrayTag) posTag).getAsIntArray();
                pos = new BlockPos(arr[0], arr[1], arr[2]);
            } else if (posTag != null && posTag.getId() == Tag.TAG_COMPOUND) {
                // 1.20.4- BlockPos NBT 格式：{X,Y,Z}
                CompoundTag posC = (CompoundTag) posTag;
                pos = new BlockPos(posC.getInt("X"), posC.getInt("Y"), posC.getInt("Z"));
            } else {
                // 旧存档：vanilla 位布局 long
                pos = BlockPos.of(nbt.getLong("Position"));
            }
            try {
                F_POSITION.set(exception, pos);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        }
        cir.setReturnValue(exception);
    }
}
