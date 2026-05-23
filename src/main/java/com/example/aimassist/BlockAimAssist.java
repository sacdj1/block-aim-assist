package com.example.aimassist;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keybinding.v1.KeyBindingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.world.WorldRenderEvents;
import net.minecraft.block.AirBlock;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.block.FluidBlock;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.render.RenderLayer;
import net.minecraft.client.render.RenderLayers;
import net.minecraft.client.render.VertexConsumer;
import net.minecraft.client.render.VertexConsumerProvider;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.hit.HitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.RaycastContext;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

import java.util.Random;

public class BlockAimAssist {

    private record FaceInfo(Vec3d center, Vec3d normal, Vec3d tangentA, Vec3d tangentB) {}

    private static KeyBinding toggleKey;
    private static final Random rng = new Random();

    private static BlockPos lockedTarget   = null;
    private static FaceInfo lockedFace     = null;
    private static Vec3d    lockedAimPt    = null;
    private static Vec3d    lastEyeForFace = null;
    private static float smoothYaw         = 0f;
    private static float smoothPitch       = 0f;
    private static boolean smoothInit      = false;
    private static BlockPos cooldownPos    = null;
    private static int cooldownTicks       = 0;
    private static float velYaw            = 0f;
    private static float velPitch          = 0f;

    static RenderLayer linesLayer() {
        return RenderLayers.lines();
    }

    public static void init() {
        AimAssistConfig.load();
        toggleKey = KeyBindingHelper.registerKeyBinding(new KeyBinding(
            "key.block-aim-assist.toggle",
            InputUtil.Type.KEYSYM,
            GLFW.GLFW_KEY_F4,
            new KeyBinding.Category(Identifier.of("block-aim-assist", "category"))
        ));
        ClientTickEvents.END_CLIENT_TICK.register(BlockAimAssist::onTick);
        WorldRenderEvents.AFTER_ENTITIES.register(BlockAimAssist::onRender);
    }

    private static void onTick(MinecraftClient mc) {
        if (cooldownTicks > 0) cooldownTicks--;

        while (toggleKey.wasPressed()) {
            AimAssistConfig.INSTANCE.aimEnabled = !AimAssistConfig.INSTANCE.aimEnabled;
            AimAssistConfig.save();
            lockedTarget   = null;
            lockedFace     = null;
            lockedAimPt    = null;
            lastEyeForFace = null;
            smoothInit     = false;
            cooldownPos    = null;
            cooldownTicks  = 0;
            if (mc.player != null)
                mc.player.sendMessage(Text.literal(
                    "[Aim Assist] " + (AimAssistConfig.INSTANCE.aimEnabled ? "ON" : "OFF")), true);
        }

        AimAssistConfig cfg = AimAssistConfig.INSTANCE;
        if (!cfg.aimEnabled) return;
        if (mc.player == null || mc.world == null) return;
        if (mc.currentScreen != null) return;
        if (cfg.aimOnlyBreaking  && !mc.options.attackKey.isPressed()) return;
        if (cfg.aimOnlyPlacing   && !mc.options.useKey.isPressed())    return;
        if (cfg.aimOnlyCrouching && !mc.player.isSneaking())           return;

        Vec3d eyePos     = mc.player.getEyePos();
        float currentYaw   = mc.player.getYaw();
        float currentPitch = mc.player.getPitch();

        if (lockedTarget != null && !isValidLock(mc, lockedTarget, eyePos, cfg)) {
            cooldownPos   = lockedTarget;
            cooldownTicks = 40;
            lockedTarget  = null;
            lockedFace    = null;
            lockedAimPt   = null;
            smoothInit    = false;
        }
        if (lockedTarget == null) {
            lockedTarget = findBestBlock(mc, eyePos, currentYaw, currentPitch, cfg);
            smoothInit = false;
        }
        if (lockedTarget == null) return;

        boolean needFace = lastEyeForFace == null
                        || lastEyeForFace.squaredDistanceTo(eyePos) > 0.0225;
        if (needFace) {
            FaceInfo newFace = computeBestVisibleFace(mc, eyePos, lockedTarget);
            if (newFace != null) {
                lockedFace     = newFace;
                lastEyeForFace = eyePos;
            }
        }
        if (lockedFace == null) return;

        lockedAimPt = findVisiblePoint(mc, eyePos, lockedFace, lockedTarget);
        if (lockedAimPt == null) {
            FaceInfo fallback = computeBestVisibleFace(mc, eyePos, lockedTarget);
            if (fallback != null) {
                lockedFace     = fallback;
                lastEyeForFace = eyePos;
                lockedAimPt    = findVisiblePoint(mc, eyePos, lockedFace, lockedTarget);
            }
        }
        if (lockedAimPt == null && lockedFace != null) {
            lockedAimPt = lockedFace.center;
        }
        if (lockedAimPt == null) {
            lockedTarget   = null;
            lockedFace     = null;
            lastEyeForFace = null;
            return;
        }

        boolean inZone = inStopZone(eyePos, lockedFace, lockedAimPt, currentYaw, currentPitch, cfg.aimStopMargin);
        if (inZone && !cfg.aimForCenter) return;

        float[] angles  = calcAngles(eyePos, lockedAimPt);
        float trueYaw   = angles[0];
        float truePitch = angles[1];

        if (!smoothInit) {
            smoothYaw   = currentYaw;
            smoothPitch = currentPitch;
            velYaw      = 0f;
            velPitch    = 0f;
            smoothInit  = true;
        }

        float ts = (float) cfg.aimTargetSmooth;
        smoothYaw   = MathHelper.wrapDegrees(smoothYaw + MathHelper.wrapDegrees(trueYaw - smoothYaw) * ts);
        smoothPitch = smoothPitch + (truePitch - smoothPitch) * ts;

        float yawDiff   = MathHelper.wrapDegrees(smoothYaw - currentYaw);
        float pitchDiff = smoothPitch - currentPitch;

        if (Math.abs(yawDiff) < 0.01f && Math.abs(pitchDiff) < 0.01f) return;

        if (cfg.aimInterpolation) {
            float accel    = (float) cfg.aimInterpolAccel;
            float friction = (float) cfg.aimInterpolFriction;
            velYaw   = (velYaw   + yawDiff   * accel) * friction;
            velPitch = (velPitch + pitchDiff * accel) * friction;
            if (cfg.aimHumanize) {
                float varY = (float)(1.0 + (rng.nextDouble() * 2 - 1) * cfg.aimSpeedVar);
                float varP = (float)(1.0 + (rng.nextDouble() * 2 - 1) * cfg.aimSpeedVar);
                float j  = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                float jp = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                mc.player.setYaw(currentYaw + velYaw * varY + j);
                mc.player.setPitch(MathHelper.clamp(currentPitch + velPitch * varP + jp, -90f, 90f));
            } else {
                mc.player.setYaw(currentYaw + velYaw);
                mc.player.setPitch(MathHelper.clamp(currentPitch + velPitch, -90f, 90f));
            }
        } else {
            float t = inZone ? (float) cfg.aimCenterSpeed : (float) cfg.aimSpeed;
            if (cfg.aimHumanize && !inZone) {
                float maxDiff = Math.max(Math.abs(yawDiff), Math.abs(pitchDiff));
                float easeOut = 1f - (float) Math.pow(Math.max(0, 1f - maxDiff / 30f), 2);
                t *= Math.max(0.3f, easeOut);
                t *= (float)(1.0 + (rng.nextDouble() * 2 - 1) * cfg.aimSpeedVar);
                t  = MathHelper.clamp(t, 0.01f, 1f);
                float j  = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                float jp = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                mc.player.setYaw(currentYaw + yawDiff * t + j);
                mc.player.setPitch(MathHelper.clamp(currentPitch + pitchDiff * t + jp, -90f, 90f));
            } else {
                mc.player.setYaw(currentYaw + yawDiff * t);
                mc.player.setPitch(MathHelper.clamp(currentPitch + pitchDiff * t, -90f, 90f));
            }
        }
    }

    // ── Visualizer ────────────────────────────────────────────────────────────

    private static void onRender(WorldRenderContext ctx) {
        AimAssistConfig cfg = AimAssistConfig.INSTANCE;
        if (!cfg.aimEnabled || !cfg.aimVisualizerEnabled || lockedFace == null) return;

        MinecraftClient mc = MinecraftClient.getInstance();
        VertexConsumerProvider.Immediate consumers =
                mc.getBufferBuilders().getEntityVertexConsumers();

        Vec3d cam = ctx.gameRenderer().getCamera().getCameraPos();
        MatrixStack matrices = new MatrixStack();
        MatrixStack.Entry entry = matrices.peek();
        VertexConsumer buf = consumers.getBuffer(linesLayer());

        if (lockedAimPt == null) return;
        double m = cfg.aimStopMargin;
        Vec3d  c = lockedAimPt.add(lockedFace.normal.multiply(0.002));
        Vec3d  a = lockedFace.tangentA.multiply(m);
        Vec3d  b = lockedFace.tangentB.multiply(m);

        float[] c1 = rel(c.add(a).add(b),           cam);
        float[] c2 = rel(c.add(a).subtract(b),      cam);
        float[] c3 = rel(c.subtract(a).subtract(b), cam);
        float[] c4 = rel(c.subtract(a).add(b),      cam);

        line(buf, entry, c1[0],c1[1],c1[2], c2[0],c2[1],c2[2], 0,220,255, 2f);
        line(buf, entry, c2[0],c2[1],c2[2], c3[0],c3[1],c3[2], 0,220,255, 2f);
        line(buf, entry, c3[0],c3[1],c3[2], c4[0],c4[1],c4[2], 0,220,255, 2f);
        line(buf, entry, c4[0],c4[1],c4[2], c1[0],c1[1],c1[2], 0,220,255, 2f);

        GL11.glDisable(GL11.GL_DEPTH_TEST);
        consumers.draw(linesLayer());
        GL11.glEnable(GL11.GL_DEPTH_TEST);
    }

    private static float[] rel(Vec3d v, Vec3d cam) {
        return new float[]{(float)(v.x - cam.x), (float)(v.y - cam.y), (float)(v.z - cam.z)};
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    private static boolean inStopZone(Vec3d eye, FaceInfo face, Vec3d aimPt,
                                      float yaw, float pitch, double margin) {
        Vec3d dir   = lookVector(yaw, pitch);
        double denom = dir.dotProduct(face.normal);
        if (Math.abs(denom) < 1e-6) return false;
        double t = aimPt.subtract(eye).dotProduct(face.normal) / denom;
        if (t <= 0) return false;
        Vec3d hit  = eye.add(dir.multiply(t));
        Vec3d diff = hit.subtract(aimPt);
        return Math.abs(diff.dotProduct(face.tangentA)) <= margin
            && Math.abs(diff.dotProduct(face.tangentB)) <= margin;
    }

    private static Vec3d findVisiblePoint(MinecraftClient mc, Vec3d eye, FaceInfo face, BlockPos targetPos) {
        Vec3d n  = face.normal;
        Vec3d ta = face.tangentA, tb = face.tangentB;
        Vec3d cin = face.center.subtract(n.multiply(0.02));
        double m  = 0.45;
        Vec3d[] checks = {
            cin,
            cin.add(ta.multiply(m)).add(tb.multiply(m)),
            cin.add(ta.multiply(m)).subtract(tb.multiply(m)),
            cin.subtract(ta.multiply(m)).add(tb.multiply(m)),
            cin.subtract(ta.multiply(m)).subtract(tb.multiply(m)),
            cin.add(ta.multiply(m)),
            cin.subtract(ta.multiply(m)),
            cin.add(tb.multiply(m)),
            cin.subtract(tb.multiply(m)),
        };
        Vec3d cout = face.center.add(n.multiply(0.01));
        Vec3d[] aims = {
            cout,
            cout.add(ta.multiply(m)).add(tb.multiply(m)),
            cout.add(ta.multiply(m)).subtract(tb.multiply(m)),
            cout.subtract(ta.multiply(m)).add(tb.multiply(m)),
            cout.subtract(ta.multiply(m)).subtract(tb.multiply(m)),
            cout.add(ta.multiply(m)),
            cout.subtract(ta.multiply(m)),
            cout.add(tb.multiply(m)),
            cout.subtract(tb.multiply(m)),
        };
        for (int i = 0; i < checks.length; i++) {
            var hit = mc.world.raycast(new RaycastContext(eye, checks[i],
                    RaycastContext.ShapeType.OUTLINE,
                    RaycastContext.FluidHandling.NONE, mc.player));
            if (hit.getBlockPos().equals(targetPos)) return aims[i];
        }
        return null;
    }

    private static FaceInfo computeBestVisibleFace(MinecraftClient mc, Vec3d eye, BlockPos pos) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
        double bx0 = pos.getX(), bx1 = bx0 + 1;
        double by0 = pos.getY(), by1 = by0 + 1;
        double bz0 = pos.getZ(), bz1 = bz0 + 1;

        Vec3d eyeDir = eye.subtract(cx, cy, cz).normalize();

        FaceInfo bestVisible  = null;
        double   bestVisDot   = -2;
        FaceInfo bestFallback = null;
        double   bestFbDot    = -2;

        for (int axis = 0; axis < 3; axis++) {
            for (int side : new int[]{-1, 1}) {
                double dot = (axis == 0 ? side * eyeDir.x
                            : axis == 1 ? side * eyeDir.y
                            :             side * eyeDir.z);
                if (dot <= 0) continue;

                int ax = axis == 0 ? side : 0;
                int ay = axis == 1 ? side : 0;
                int az = axis == 2 ? side : 0;
                if (mc.world.getBlockState(pos.add(ax, ay, az))
                            .isSolidBlock(mc.world, pos.add(ax, ay, az))) continue;

                FaceInfo face = makeFaceInfo(axis, side, cx, cy, cz, bx0, bx1, by0, by1, bz0, bz1);

                if (dot > bestFbDot) { bestFbDot = dot; bestFallback = face; }

                if (findVisiblePoint(mc, eye, face, pos) != null && dot > bestVisDot) {
                    bestVisDot = dot; bestVisible = face;
                }
            }
        }
        return bestVisible != null ? bestVisible : bestFallback;
    }

    private static FaceInfo makeFaceInfo(int axis, int side,
                                         double cx, double cy, double cz,
                                         double bx0, double bx1, double by0, double by1, double bz0, double bz1) {
        return switch (axis) {
            case 0 -> new FaceInfo(new Vec3d(side > 0 ? bx1 : bx0, cy, cz),
                                   new Vec3d(side, 0, 0),
                                   new Vec3d(0, 1, 0), new Vec3d(0, 0, 1));
            case 2 -> new FaceInfo(new Vec3d(cx, cy, side > 0 ? bz1 : bz0),
                                   new Vec3d(0, 0, side),
                                   new Vec3d(1, 0, 0), new Vec3d(0, 1, 0));
            default -> new FaceInfo(new Vec3d(cx, side > 0 ? by1 : by0, cz),
                                    new Vec3d(0, side, 0),
                                    new Vec3d(1, 0, 0), new Vec3d(0, 0, 1));
        };
    }

    private static boolean isValidLock(MinecraftClient mc, BlockPos pos,
                                       Vec3d eyePos, AimAssistConfig cfg) {
        if (mc.world == null) return false;
        if (!isTargetBlock(mc.world.getBlockState(pos).getBlock(), cfg)) return false;
        return eyePos.distanceTo(Vec3d.ofCenter(pos)) <= cfg.aimRange;
    }

    private static BlockPos findBestBlock(MinecraftClient mc, Vec3d eyePos,
                                          float yaw, float pitch, AimAssistConfig cfg) {
        BlockPos result = scanBlocks(mc, eyePos, yaw, pitch, cfg, true, true);
        if (result != null) return result;
        result = scanBlocks(mc, eyePos, yaw, pitch, cfg, false, true);
        if (result != null) return result;
        return scanBlocks(mc, eyePos, yaw, pitch, cfg, false, false);
    }

    private static BlockPos scanBlocks(MinecraftClient mc, Vec3d eyePos,
                                       float yaw, float pitch, AimAssistConfig cfg,
                                       boolean useFov, boolean requireVisible) {
        int r = (int) Math.ceil(cfg.aimRange);
        BlockPos playerBlock = mc.player.getBlockPos();
        double fovCos = useFov ? Math.cos(Math.toRadians(cfg.aimFov)) : -1.0;
        Vec3d lookDir = lookVector(yaw, pitch);

        BlockPos best      = null;
        double   bestScore = Double.MAX_VALUE;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = playerBlock.add(dx, dy, dz);
                    var state = mc.world.getBlockState(pos);
                    if (!isTargetBlock(state.getBlock(), cfg)) continue;
                    if (state.getHardness(mc.world, pos) < 0) continue;
                    if (pos.equals(cooldownPos) && cooldownTicks > 0) continue;

                    Vec3d center = Vec3d.ofCenter(pos);
                    double dist = eyePos.distanceTo(center);
                    if (dist > cfg.aimRange) continue;

                    Vec3d  dir = center.subtract(eyePos).normalize();
                    double dot = lookDir.dotProduct(dir);
                    if (dot < fovCos) continue;

                    FaceInfo face = computeBestVisibleFace(mc, eyePos, pos);
                    if (face == null) continue;
                    if (requireVisible && findVisiblePoint(mc, eyePos, face, pos) == null) continue;

                    if (dist < bestScore) { bestScore = dist; best = pos; }
                }
            }
        }
        return best;
    }

    private static boolean isTargetBlock(Block block, AimAssistConfig cfg) {
        if (block instanceof AirBlock || block instanceof FluidBlock) return false;
        if (cfg.aimTargetAll) return true;
        if (cfg.aimTargetSpawner       && block == Blocks.SPAWNER)                                                       return true;
        if (cfg.aimTargetChest         && block == Blocks.CHEST)                                                         return true;
        if (cfg.aimTargetTrappedChest  && block == Blocks.TRAPPED_CHEST)                                                 return true;
        if (cfg.aimTargetEnderChest    && block == Blocks.ENDER_CHEST)                                                   return true;
        if (cfg.aimTargetBarrel        && block == Blocks.BARREL)                                                        return true;
        if (cfg.aimTargetDiamond       && (block == Blocks.DIAMOND_ORE    || block == Blocks.DEEPSLATE_DIAMOND_ORE))    return true;
        if (cfg.aimTargetEmerald       && (block == Blocks.EMERALD_ORE    || block == Blocks.DEEPSLATE_EMERALD_ORE))    return true;
        if (cfg.aimTargetGold          && (block == Blocks.GOLD_ORE       || block == Blocks.DEEPSLATE_GOLD_ORE))       return true;
        if (cfg.aimTargetIron          && (block == Blocks.IRON_ORE       || block == Blocks.DEEPSLATE_IRON_ORE))       return true;
        if (cfg.aimTargetCoal          && (block == Blocks.COAL_ORE       || block == Blocks.DEEPSLATE_COAL_ORE))       return true;
        if (cfg.aimTargetLapis         && (block == Blocks.LAPIS_ORE      || block == Blocks.DEEPSLATE_LAPIS_ORE))      return true;
        if (cfg.aimTargetRedstone      && (block == Blocks.REDSTONE_ORE   || block == Blocks.DEEPSLATE_REDSTONE_ORE))   return true;
        if (cfg.aimTargetAncientDebris && block == Blocks.ANCIENT_DEBRIS)                                                return true;
        if (cfg.aimTargetObsidian      && (block == Blocks.OBSIDIAN       || block == Blocks.CRYING_OBSIDIAN))          return true;
        if (cfg.aimTargetCustom && !cfg.customAimBlocks.isEmpty()) {
            String id = net.minecraft.registry.Registries.BLOCK.getId(block).toString();
            if (cfg.customAimBlocks.contains(id)) return true;
        }
        return false;
    }

    private static Vec3d lookVector(float yaw, float pitch) {
        float yr   = (float) Math.toRadians(yaw);
        float pr   = (float) Math.toRadians(pitch);
        float cosP = MathHelper.cos(-pr);
        return new Vec3d(-MathHelper.sin(yr) * cosP, -MathHelper.sin(pr), MathHelper.cos(yr) * cosP);
    }

    private static float[] calcAngles(Vec3d from, Vec3d to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double h  = Math.sqrt(dx * dx + dz * dz);
        return new float[]{
            (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f,
            (float) -Math.toDegrees(Math.atan2(dy, h))
        };
    }

    static void line(VertexConsumer buf, MatrixStack.Entry entry,
                     float x1, float y1, float z1,
                     float x2, float y2, float z2,
                     int r, int g, int b, float lw) {
        float dx = x2-x1, dy = y2-y1, dz = z2-z1;
        float len = (float) Math.sqrt(dx*dx + dy*dy + dz*dz);
        if (len == 0) return;
        float ldx = dx/len, ldy = dy/len, ldz = dz/len;

        float nx, ny, nz;
        if (Math.abs(ldy) < 0.9f) {
            nx = ldz; ny = 0f; nz = -ldx;
        } else {
            nx = 0f; ny = -ldz; nz = ldy;
        }
        float nlen = (float) Math.sqrt(nx*nx + ny*ny + nz*nz);
        if (nlen < 1e-6f) { nx = 1; ny = 0; nz = 0; } else { nx /= nlen; ny /= nlen; nz /= nlen; }

        buf.vertex(entry, x1,y1,z1).color(r,g,b,255).normal(entry,  nx,  ny,  nz).lineWidth(lw);
        buf.vertex(entry, x2,y2,z2).color(r,g,b,255).normal(entry, -nx, -ny, -nz).lineWidth(lw);
    }
}
