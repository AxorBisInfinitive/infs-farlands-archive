package com.inf.farlands.mixin.compat.create;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;

import com.simibubi.create.content.contraptions.Contraption;

import java.util.Objects;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.HashMapPalette;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Create 6.0.10 版本绑定，升级即碎。
 *
 * <p>Contraption 的 paletted 序列化用 {@code putLong("Pos", pos.asLong())} 写
 * 方块位置（跨进程 spawn 同步 + 跨存档持久化），读端 {@code BlockPos.of(getLong)}
 * 反解。本 mod 的 BlockPos.asLong 是 3int 哈希（进程内 side-channel）——跨进程/
 * 跨存档时读端 miss → 位解码垃圾坐标 → contraption 方块位置全错。
 *
 * <p>修复：写端把 "Pos" 改为 BlockPos NBT（三 int，NbtUtils.writeBlockPos），
 * 读端优先读三 int；旧 paletted 存档的 "Pos" 是 vanilla 位布局 long（Create
 * 一直用 pos.asLong() = vanilla 布局）→ 走 BlockPos.of 的位解码 fallback
 * 恰好正确 → 双格式兼容自动成立。格式变化仅本 mod 环境内自洽，原版 Create
 * 无法读新格式（getLong 类型不匹配返回 0），卸载本 mod 时 contraption 存档
 * 坐标损坏——接受代价。
 *
 * <p>paletted 骨架（Palette/BlockList/State/Data/UpdateTag）全部保留，仅
 * BlockList 条目的 Pos 字段类型 long → compound。
 */
@Pseudo
@Mixin(targets = "com.simibubi.create.content.contraptions.Contraption")
public abstract class ContraptionMixin {

    /**
     * 写端：{@code c.putLong("Pos", pos.asLong())} → {@code c.put("Pos",
     * NbtUtils.writeBlockPos(pos))}。value 参数是 asLong 结果（3int 哈希，
     * 不可逆），必须用 @Local 抓调用点作用域内的 BlockPos 局部变量
     * （writeBlocksCompound 循环体 L915 `BlockPos pos = block.pos()`，L919+
     * 继续使用 → 槽存活）。putLong 在 writeBlocksCompound 内仅一处。
     */
    @WrapOperation(method = "writeBlocksCompound",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/CompoundTag;putLong(Ljava/lang/String;J)V"))
    private static void compatWritePos(CompoundTag instance, String key, long value, Operation<Void> original,
            @Local BlockPos pos) {
        instance.put(key, NbtUtils.writeBlockPos(pos));
    }

    /**
     * 读端：readStructureBlockInfo（static private，paletted 分支 L1001）——
     * "Pos" 为 compound（本 mod 新格式）→ 三 int 直接构造；"Pos" 为 long
     * （旧 paletted 存档，vanilla 位布局）→ BlockPos.of（我们的位解码
     * fallback 即 vanilla 布局解码）。State/Data 逻辑与 Create 原实现一致。
     */
    @Inject(method = "readStructureBlockInfo", at = @At("HEAD"), cancellable = true)
    private static void compatReadStructureBlockInfo(CompoundTag blockListEntry, HashMapPalette<BlockState> palette,
            CallbackInfoReturnable<StructureBlockInfo> cir) {
        Tag posTag = blockListEntry.get("Pos");
        // 诊断日志（CTP-READ）：确认列车路径的 Pos 读取，验证后删除
        com.inf.farlands.InfFarlands.LOGGER.info("CTP-READ posTagId={} raw={}",
                posTag == null ? -1 : posTag.getId(), posTag == null ? "null" : posTag.toString());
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
            // 旧 paletted 存档：vanilla 位布局 long
            pos = BlockPos.of(blockListEntry.getLong("Pos"));
        }
        BlockState state = Objects.requireNonNull(palette.valueFor(blockListEntry.getInt("State")));
        CompoundTag data = blockListEntry.contains("Data") ? blockListEntry.getCompound("Data") : null;
        com.inf.farlands.InfFarlands.LOGGER.info("CTP-READ pos={},{},{}", pos.getX(), pos.getY(), pos.getZ());
        cir.setReturnValue(new StructureBlockInfo(pos, state, data));
    }

    /** 诊断日志（CTP-FROMNBT）：fromNBT 后 blocks 条目数——列车隐形判定（0 = 序列化没读到），验证后删除。 */
    @Inject(method = "fromNBT", at = @At("RETURN"))
    private static void compatFromNbt(Level world, CompoundTag nbt, boolean spawnData,
            CallbackInfoReturnable<Contraption> cir) {
        Contraption c = cir.getReturnValue();
        if (c != null) {
            com.inf.farlands.InfFarlands.LOGGER.info("CTP-FROMNBT type={} blocks={} bounds={}",
                    nbt.getString("Type"), c.getBlocks().size(), c.bounds);
        } else {
            com.inf.farlands.InfFarlands.LOGGER.info("CTP-FROMNBT null");
        }
    }
}
