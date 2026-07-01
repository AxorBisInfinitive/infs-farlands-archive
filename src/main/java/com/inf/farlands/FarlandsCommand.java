package com.inf.farlands;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.DoubleArgumentType;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.border.WorldBorder;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.level.levelgen.synth.PerlinNoise;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@EventBusSubscriber(modid = InfFarlands.MODID)
public class FarlandsCommand {

    @SubscribeEvent
    public static void onRegisterCommands(RegisterCommandsEvent event) {
        CommandDispatcher<CommandSourceStack> dispatcher =
            event.getDispatcher();

        dispatcher.register(
            Commands.literal("farlands")
                .executes(ctx -> {
                    ServerPlayer player = ctx.getSource().getPlayer();
                    WorldBorder border =
                        player != null
                            ? player.serverLevel().getWorldBorder()
                            : ctx.getSource().getLevel().getWorldBorder();
                    ctx.getSource().sendSuccess(
                        () ->
                            Component.literal(
                                "Config: enableFarLands=" +
                                    Config.enableFarLands +
                                    " octaveAccelThreshold=" +
                                    Config.octaveAccelThreshold +
                                    " accelMultiplier=" +
                                    Config.accelMultiplier +
                                    " borderAbsoluteMax=" +
                                    Config.borderAbsoluteMax +
                                    "\nWorldBorder: size=" +
                                    border.getSize() +
                                    " absMax=" +
                                    border.getAbsoluteMaxSize() +
                                    " minX=" +
                                    border.getMinX() +
                                    " maxX=" +
                                    border.getMaxX()
                            ),
                        false
                    );
                    return 1;
                })
                .then(
                    Commands.literal("border")
                        .then(
                            Commands.literal("set").then(
                                Commands.argument(
                                    "size",
                                    DoubleArgumentType.doubleArg(1.0)
                                ).executes(ctx -> {
                                    double size = DoubleArgumentType.getDouble(
                                        ctx,
                                        "size"
                                    );
                                    WorldBorder border = ctx
                                        .getSource()
                                        .getLevel()
                                        .getWorldBorder();
                                    border.setSize(size);
                                    ctx.getSource().sendSuccess(
                                        () ->
                                            Component.translatable(
                                                "commands.worldborder.set",
                                                String.format("%.0f", size)
                                            ),
                                        true
                                    );
                                    return 1;
                                })
                            )
                        )
                        .then(
                            Commands.literal("get").executes(ctx -> {
                                WorldBorder border = ctx
                                    .getSource()
                                    .getLevel()
                                    .getWorldBorder();
                                ctx.getSource().sendSuccess(
                                    () ->
                                        Component.translatable(
                                            "commands.worldborder.get",
                                            String.format(
                                                "%.0f",
                                                border.getSize()
                                            )
                                        ),
                                    false
                                );
                                return 1;
                            })
                        )
                )
                .then(
                    Commands.literal("tp").then(
                        Commands.argument(
                            "x",
                            DoubleArgumentType.doubleArg()
                        ).then(
                            Commands.argument(
                                "y",
                                DoubleArgumentType.doubleArg()
                            ).then(
                                Commands.argument(
                                    "z",
                                    DoubleArgumentType.doubleArg()
                                ).executes(ctx -> {
                                    double x = DoubleArgumentType.getDouble(
                                        ctx,
                                        "x"
                                    );
                                    double y = DoubleArgumentType.getDouble(
                                        ctx,
                                        "y"
                                    );
                                    double z = DoubleArgumentType.getDouble(
                                        ctx,
                                        "z"
                                    );
                                    ServerPlayer player = ctx
                                        .getSource()
                                        .getPlayerOrException();
                                    player.connection.teleport(
                                        x,
                                        y,
                                        z,
                                        player.getYRot(),
                                        player.getXRot()
                                    );
                                    ctx.getSource().sendSuccess(
                                        () ->
                                            Component.translatable(
                                                "commands.teleport.success.location.single",
                                                player.getDisplayName(),
                                                String.format("%.2f", x),
                                                String.format("%.2f", y),
                                                String.format("%.2f", z)
                                            ),
                                        true
                                    );
                                    return 1;
                                })
                            )
                        )
                    )
                )
                .then(
                    Commands.literal("test").executes(ctx -> {
                        ServerPlayer player = ctx.getSource().getPlayer();
                        ServerLevel level = ctx.getSource().getLevel();
                        List<String> results = runTests(level, player);
                        for (String line : results) {
                            ctx.getSource().sendSuccess(
                                () -> Component.literal(line),
                                false
                            );
                        }
                        return 1;
                    })
                )
                .then(
                    Commands.literal("dump").executes(ctx -> {
                        ServerPlayer player = ctx
                            .getSource()
                            .getPlayerOrException();
                        WorldBorder border = player
                            .serverLevel()
                            .getWorldBorder();
                        ctx.getSource().sendSuccess(
                            () ->
                                Component.literal(
                                    "Player: x=" +
                                        player.getX() +
                                        " y=" +
                                        player.getY() +
                                        " z=" +
                                        player.getZ() +
                                        "\n" +
                                        "WorldBorder: size=" +
                                        border.getSize() +
                                        " absMax=" +
                                        border.getAbsoluteMaxSize() +
                                        "\n" +
                                        "  minX=" +
                                        border.getMinX() +
                                        " maxX=" +
                                        border.getMaxX() +
                                        "\n" +
                                        "  minZ=" +
                                        border.getMinZ() +
                                        " maxZ=" +
                                        border.getMaxZ()
                                ),
                            false
                        );
                        return 1;
                    })
                )
        );
    }

    private static List<String> runTests(
        ServerLevel level,
        ServerPlayer player
    ) {
        List<String> out = new ArrayList<>();
        int pass = 0,
            fail = 0;
        final String G = "§a",
            R = "§c",
            W = "§f";
        double origX = 0,
            origY = 64,
            origZ = 0;
        if (player != null) {
            origX = player.getX();
            origY = player.getY();
            origZ = player.getZ();
        }

        // Test 1: PerlinNoise.wrap
        try {
            double wrapIn = 12550821.0;
            double wrapOut = PerlinNoise.wrap(wrapIn);
            if (Math.abs(wrapOut - wrapIn) < 0.001) {
                out.add(
                    G +
                        "[PASS]" +
                        W +
                        " 1. PerlinNoise.wrap: identity (%.0f)".formatted(
                            wrapOut
                        )
                );
                pass++;
            } else {
                out.add(
                    R +
                        "[FAIL]" +
                        W +
                        " 1. PerlinNoise.wrap: input %.0f → output %.0f".formatted(
                            wrapIn,
                            wrapOut
                        )
                );
                fail++;
            }
        } catch (Exception e) {
            out.add(R + "[FAIL]" + W + " 1. PerlinNoise.wrap: threw " + e);
            fail++;
        }

        // Test 2: World border
        try {
            WorldBorder border = level.getWorldBorder();
            long absMax = border.getAbsoluteMaxSize();
            double size = border.getSize();
            if (absMax >= 29999999 && size >= 29999999 * 2) {
                out.add(
                    G +
                        "[PASS]" +
                        W +
                        " 2. WorldBorder: absMax=%d size=%.0f".formatted(
                            absMax,
                            size
                        )
                );
                pass++;
            } else {
                out.add(
                    R +
                        "[FAIL]" +
                        W +
                        " 2. WorldBorder: absMax=%d size=%.0f".formatted(
                            absMax,
                            size
                        )
                );
                fail++;
            }
        } catch (Exception e) {
            out.add(R + "[FAIL]" + W + " 2. WorldBorder: threw " + e);
            fail++;
        }

        // Test 3: Entity absMoveTo (no clamping)
        try {
            if (player != null) {
                double testX = 32000000.0;
                player.absMoveTo(testX, 300.0, 0.0);
                double clamped = player.getX();
                if (Math.abs(clamped - testX) < 0.01) {
                    out.add(
                        G +
                            "[PASS]" +
                            W +
                            " 3. absMoveTo: no clamping (x=%.0f)".formatted(
                                clamped
                            )
                    );
                    pass++;
                } else {
                    out.add(
                        R +
                            "[FAIL]" +
                            W +
                            " 3. absMoveTo: x clamped to %.0f".formatted(
                                clamped
                            )
                    );
                    fail++;
                }
            }
        } catch (Exception e) {
            out.add(R + "[FAIL]" + W + " 3. absMoveTo: threw " + e);
            fail++;
        }

        // Test 4: BoundingBox.moved overflow
        try {
            BoundingBox bb = new BoundingBox(
                Integer.MAX_VALUE - 1,
                0,
                0,
                Integer.MAX_VALUE,
                10,
                10
            );
            BoundingBox moved = bb.moved(100, 0, 0);
            if (moved == bb) {
                out.add(
                    G +
                        "[PASS]" +
                        W +
                        " 4. BoundingBox.moved: overflow returned self"
                );
                pass++;
            } else {
                out.add(
                    R +
                        "[FAIL]" +
                        W +
                        " 4. BoundingBox.moved: did not detect overflow"
                );
                fail++;
            }
        } catch (Exception e) {
            out.add(R + "[FAIL]" + W + " 4. BoundingBox.moved: threw " + e);
            fail++;
        }

        // Test 5: hasChunk extreme coords
        try {
            boolean hc = level.hasChunk(Integer.MAX_VALUE >> 4, 0);
            out.add(G + "[PASS]" + W + " 5. Level.hasChunk at extreme: " + hc);
            pass++;
        } catch (Exception e) {
            out.add(R + "[FAIL]" + W + " 5. hasChunk: threw " + e);
            fail++;
        }

        // Test 6: EntitySectionStorage query at 33.5M
        try {
            AABB bigAABB = new AABB(33554400, 0, 0, 33554500, 300, 100);
            level.getEntities(null, bigAABB);
            out.add(
                G +
                    "[PASS]" +
                    W +
                    " 6. EntitySectionStorage: getEntities at 33.5M ok"
            );
            pass++;
        } catch (Exception e) {
            out.add(R + "[FAIL]" + W + " 6. EntitySectionStorage: threw " + e);
            fail++;
        }

        // Test 7: LayerLightSectionStorage null guard
        try {
            level
                .getLightEngine()
                .getLayerListener(net.minecraft.world.level.LightLayer.BLOCK);
            out.add(
                G +
                    "[PASS]" +
                    W +
                    " 7. LayerLightSectionStorage: light engine accessible"
            );
            pass++;
        } catch (Exception e) {
            out.add(
                R + "[FAIL]" + W + " 7. LayerLightSectionStorage: threw " + e
            );
            fail++;
        }

        out.add(
            G + "--- " + pass + " passed, " + R + fail + " failed" + W + " ---"
        );
        if (
            player != null &&
            (origX != player.getX() ||
                origY != player.getY() ||
                origZ != player.getZ())
        ) {
            player.connection.teleport(
                origX,
                origY,
                origZ,
                player.getYRot(),
                player.getXRot()
            );
        }
        return out;
    }
}
