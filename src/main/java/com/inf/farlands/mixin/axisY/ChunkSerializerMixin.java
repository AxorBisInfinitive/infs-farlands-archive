package com.inf.farlands.mixin.axisY;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import com.mojang.serialization.Codec;

import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.LevelHeightAccessor;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.PalettedContainer;
import net.minecraft.world.level.chunk.PalettedContainerRO;
import net.minecraft.world.level.chunk.ProtoChunk;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.level.lighting.LevelLightEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(ChunkSerializer.class)
public class ChunkSerializerMixin {

    private static final Field F_ALL_SECTIONS;
    private static final Field F_LHA;
    private static final Codec<PalettedContainer<BlockState>> BLOCK_EC;
    private static final Method MAKE_BIOME_CODEC;
    private static final Method M_BUILD_WINDOW;

    static {
        try {
            F_ALL_SECTIONS = ChunkAccess.class.getDeclaredField("allSections");
            F_ALL_SECTIONS.setAccessible(true);
            F_LHA = ChunkAccess.class.getDeclaredField("levelHeightAccessor");
            F_LHA.setAccessible(true);

            Field bf = ChunkSerializer.class.getDeclaredField("BLOCK_STATE_CODEC");
            bf.setAccessible(true);
            @SuppressWarnings("unchecked")
            Codec<PalettedContainer<BlockState>> c = (Codec<PalettedContainer<BlockState>>) bf.get(null);
            BLOCK_EC = c;

            MAKE_BIOME_CODEC = ChunkSerializer.class.getDeclaredMethod("makeBiomeCodec", Registry.class);
            MAKE_BIOME_CODEC.setAccessible(true);

            M_BUILD_WINDOW = ChunkAccess.class.getDeclaredMethod("buildWindow", int.class, int.class);
            M_BUILD_WINDOW.setAccessible(true);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Redirect(method = "write", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/chunk/ChunkAccess;getSections()[Lnet/minecraft/world/level/chunk/LevelChunkSection;"))
    @SuppressWarnings("unchecked")
    private static LevelChunkSection[] redirectGetSections(ChunkAccess chunk) {
        try {
            LevelHeightAccessor lha = (LevelHeightAccessor) F_LHA.get(chunk);
            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            int cMin = chunk.getMinSection(), cMax = chunk.getMaxSection();
            int lMin = lha.getMinSection(), lMax = lha.getMaxSection();
            if (cMax <= lMin - 1 || cMin >= lMax + 1) {
                return new LevelChunkSection[0];
            }
            int min = Math.min(cMin, lMin);
            int max = Math.max(cMax, lMax);
            LevelChunkSection[] arr = new LevelChunkSection[max - min];
            for (int i = min; i < max; i++) {
                LevelChunkSection s = all.get(i);
                if (s == null) {
                    s = chunk.getSection(lha.getSectionIndexFromSectionY(i));
                }
                arr[i - min] = s;
            }
            return arr;
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @Redirect(method = "read", at = @At(value = "INVOKE", target = "Lnet/minecraft/nbt/CompoundTag;getByte(Ljava/lang/String;)B"))
    private static byte redirectGetY(CompoundTag tag, String key) {
        if (tag.contains(key, 3)) {
            return (byte) tag.getInt(key);
        }
        return tag.getByte(key);
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "write", at = @At("RETURN"), cancellable = true)
    private static void appendWindowSections(ServerLevel level, ChunkAccess chunk,
            CallbackInfoReturnable<CompoundTag> cir) {
        try {
            CompoundTag tag = cir.getReturnValue();
            int lMin = level.getMinSection(), lMax = level.getMaxSection();
            LevelChunkSection[] secs = chunk.getSections();
            if (secs.length == 0) return;

            Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            Codec<PalettedContainerRO<Holder<Biome>>> bioCodec =
                    (Codec<PalettedContainerRO<Holder<Biome>>>) MAKE_BIOME_CODEC.invoke(null, biomes);
            LevelLightEngine le = level.getChunkSource().getLightEngine();
            ChunkPos cpos = chunk.getPos();

            Map<Integer, LevelChunkSection> all = (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(chunk);
            ListTag list = tag.getList("sections", 10);
            // Remove stale extreme-Y entries from previous saves to prevent duplicates
            list.removeIf(e -> {
                int ey = ((CompoundTag)e).contains("Y", 3) ? ((CompoundTag)e).getInt("Y") : ((CompoundTag)e).getByte("Y");
                return ey < lMin - 1 || ey > lMax;
            });
            for (Map.Entry<Integer, LevelChunkSection> kv : all.entrySet()) {
                int sy = kv.getKey();
                if (sy >= lMin - 1 && sy <= lMax) continue;

                LevelChunkSection s = kv.getValue();
                DataLayer bl = le.getLayerListener(LightLayer.BLOCK).getDataLayerData(SectionPos.of(cpos, sy));
                DataLayer sl = le.getLayerListener(LightLayer.SKY).getDataLayerData(SectionPos.of(cpos, sy));
                boolean hasBlock = s != null && !s.hasOnlyAir();
                boolean hasLight = (bl != null && !bl.isEmpty()) || (sl != null && !sl.isEmpty());
                if (!hasBlock && !hasLight) continue;

                CompoundTag entry = new CompoundTag();
                if (hasBlock) {
                    entry.put("block_states", BLOCK_EC.encodeStart(NbtOps.INSTANCE, s.getStates()).getOrThrow());
                    entry.put("biomes", bioCodec.encodeStart(NbtOps.INSTANCE, s.getBiomes()).getOrThrow());
                }
                if (bl != null && !bl.isEmpty()) entry.putByteArray("BlockLight", bl.getData());
                if (sl != null && !sl.isEmpty()) entry.putByteArray("SkyLight", sl.getData());
                entry.putInt("Y", sy);
                list.add(entry);
            }
            tag.put("sections", list);
            cir.setReturnValue(tag);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }

    @SuppressWarnings("unchecked")
    @Inject(method = "read", at = @At("RETURN"), cancellable = true)
    private static void loadWindowSections(ServerLevel level,
            net.minecraft.world.entity.ai.village.poi.PoiManager poiManager,
            net.minecraft.world.level.chunk.storage.RegionStorageInfo regionStorageInfo,
            ChunkPos pos, CompoundTag tag,
            CallbackInfoReturnable<ProtoChunk> cir) {
        try {
            ProtoChunk proto = cir.getReturnValue();
            ChunkAccess target = proto instanceof ImposterProtoChunk ipc ? ipc.getWrapped() : proto;
            Map<Integer, LevelChunkSection> all =
                    (Map<Integer, LevelChunkSection>) F_ALL_SECTIONS.get(target);

            int lMin = level.getMinSection(), lMax = level.getMaxSection();
            Registry<Biome> biomes = level.registryAccess().registryOrThrow(Registries.BIOME);
            Codec<PalettedContainerRO<Holder<Biome>>> bioCodec =
                    (Codec<PalettedContainerRO<Holder<Biome>>>) MAKE_BIOME_CODEC.invoke(null, biomes);

            ListTag list = tag.getList("sections", 10);
            int minSy = Integer.MAX_VALUE, maxSy = Integer.MIN_VALUE;
            boolean added = false;

            for (int i = 0; i < list.size(); i++) {
                CompoundTag entry = list.getCompound(i);
                int sy = entry.contains("Y", 3) ? entry.getInt("Y") : entry.getByte("Y");
                if (sy >= lMin - 1 && sy <= lMax) continue;

                if (entry.contains("block_states", 10) && entry.contains("biomes", 10)) {
                    PalettedContainer<BlockState> states = BLOCK_EC
                            .parse(NbtOps.INSTANCE, entry.getCompound("block_states"))
                            .getOrThrow(ChunkSerializer.ChunkReadException::new);
                    PalettedContainerRO<Holder<Biome>> bios = (PalettedContainerRO<Holder<Biome>>) bioCodec
                            .parse(NbtOps.INSTANCE, entry.getCompound("biomes"))
                            .getOrThrow(ChunkSerializer.ChunkReadException::new);
                    LevelChunkSection s = new LevelChunkSection(states,
                            (PalettedContainerRO<Holder<Biome>>) bios);
                    all.put(sy, s);
                    if (sy < minSy) minSy = sy;
                    if (sy > maxSy) maxSy = sy;
                    added = true;
                }
            }

            if (added) {
                M_BUILD_WINDOW.invoke(target, minSy, maxSy);
            }
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
