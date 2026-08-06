package com.inf.farlands.mixin;

import net.neoforged.fml.ModList;

import org.spongepowered.asm.mixin.extensibility.IMixinConfigPlugin;
import org.spongepowered.asm.mixin.extensibility.IMixinInfo;
import org.objectweb.asm.tree.ClassNode;

import java.util.List;
import java.util.Set;

/**
 * Mixin 条件化：sodium 加载时不应用 render.LevelRendererMixin。
 *
 * 冲突根因：该 mixin @Overwrite renderSnowAndRain（#24 循环溢出 + #25 UV 修复），
 * 而 sodium 的 features.options.weather.LevelRendererMixin 要在同一方法内
 * @Redirect getFancyWeather——Mixin 规则：被 @Overwrite 的方法带 merged 标记，
 * 后续注入器拒绝注入 → sodium mixin 应用失败 → 启动 CTD。
 *
 * sodium 有自己的 renderSnowAndRain 处理链，加载时跳过我们的注入；
 * 未加载 sodium 时我们的 @Overwrite 生效（#24/#25 修复）。
 * （T3/T4 诊断 @Inject 同属该类，一并跳过——诊断代码本待清理）
 */
public class InfFarlandsMixinConfigPlugin implements IMixinConfigPlugin {

    @Override
    public void onLoad(String mixinPackage) {
    }

    @Override
    public String getRefMapperConfig() {
        return null;
    }

    @Override
    public boolean shouldApplyMixin(String targetClassName, String mixinClassName) {
        if ("com.inf.farlands.mixin.render.LevelRendererMixin".equals(mixinClassName)) {
            return !ModList.get().isLoaded("sodium");
        }
        return true;
    }

    @Override
    public void acceptTargets(Set<String> myTargets, Set<String> otherTargets) {
    }

    @Override
    public List<String> getMixins() {
        return null;
    }

    @Override
    public void preApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }

    @Override
    public void postApply(String targetClassName, ClassNode targetClass, String mixinClassName, IMixinInfo mixinInfo) {
    }
}
