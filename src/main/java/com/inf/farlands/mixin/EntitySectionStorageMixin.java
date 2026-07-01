package com.inf.farlands.mixin;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.LongAVLTreeSet;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongSortedSet;
import net.minecraft.core.SectionPos;
import net.minecraft.util.AbortableIterationConsumer;
import net.minecraft.world.level.entity.EntityAccess;
import net.minecraft.world.level.entity.EntitySection;
import net.minecraft.world.level.entity.EntitySectionStorage;
import net.minecraft.world.phys.AABB;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Overwrite;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(EntitySectionStorage.class)
public abstract class EntitySectionStorageMixin<T extends EntityAccess> {

    @Shadow
    private LongSortedSet sectionIds;

    @Shadow
    private Long2ObjectMap<EntitySection<T>> sections;

    @Overwrite
    public void forEachAccessibleNonEmptySection(
        AABB bounds,
        AbortableIterationConsumer<EntitySection<T>> consumer
    ) {
        int minSecX = SectionPos.posToSectionCoord(bounds.minX - 2.0);
        int maxSecX = SectionPos.posToSectionCoord(bounds.maxX + 2.0);
        int minSecZ = SectionPos.posToSectionCoord(bounds.minZ - 2.0);
        int maxSecZ = SectionPos.posToSectionCoord(bounds.maxZ + 2.0);
        int minY = SectionPos.posToSectionCoord(bounds.minY - 4.0);
        int maxY = SectionPos.posToSectionCoord(bounds.maxY + 0.0);

        for (int x = minSecX; x <= maxSecX; x++) {
            long lo = SectionPos.asLong(x, 0, 0);
            LongIterator it = this.sectionIds.tailSet(lo).iterator();
            while (it.hasNext()) {
                long key = it.nextLong();
                if (SectionPos.x(key) != x) break;
                int y = SectionPos.y(key);
                int z = SectionPos.z(key);
                if (y >= minY && y <= maxY && z >= minSecZ && z <= maxSecZ) {
                    EntitySection<T> section = this.sections.get(key);
                    if (
                        section != null &&
                        !section.isEmpty() &&
                        section.getStatus().isAccessible() &&
                        consumer.accept(section).shouldAbort()
                    ) {
                        return;
                    }
                }
            }
        }
    }

    @Redirect(
        method = "getChunkSections",
        at = @At(
            value = "INVOKE",
            target = "Lit/unimi/dsi/fastutil/longs/LongSortedSet;subSet(JJ)Lit/unimi/dsi/fastutil/longs/LongSortedSet;"
        )
    )
    private LongSortedSet safeSubSet(LongSortedSet set, long from, long to) {
        if (from > to) return new LongAVLTreeSet();
        return set.subSet(from, to);
    }
}
