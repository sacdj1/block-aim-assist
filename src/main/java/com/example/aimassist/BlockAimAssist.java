package com.example.aimassist;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderContext;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import org.lwjgl.glfw.GLFW;

import java.util.Random;

public class BlockAimAssist {

    /** Cached face info set once when a new target is locked. */
    private record FaceInfo(Vec3 center, Vec3 normal, Vec3 tangentA, Vec3 tangentB) {}

    private static KeyMapping toggleKey;
    private static final Random rng = new Random();

    private static BlockPos lockedTarget  = null;
    private static FaceInfo lockedFace    = null;
    private static Vec3    lockedAimPt   = null;
    private static Vec3    lastEyeForFace = null; // eye pos when face was last computed
    private static float smoothYaw        = 0f;
    private static float smoothPitch      = 0f;
    private static boolean smoothInit     = false;
    private static BlockPos cooldownPos        = null;
    private static int cooldownTicks           = 0;
    private static int oneshotGlobalCooldown   = 0; // safety-cap ticks before one-shot can re-acquire a lock
    private static BlockPos oneshotWatchPos    = null; // block being watched to detect it actually broke
    private static Block    oneshotWatchBlock  = null; // block type at oneshotWatchPos when the cooldown started
    private static Vec3    lastBedrockCenter  = null; // centre of the last one-shot target, keeps picks local
    private static float velYaw           = 0f;
    private static float velPitch         = 0f;

    // "Require Reaching Goal To Mine": tracks whether the crosshair was already in the stop zone
    // last tick (so a fresh entry rolls a NEW randomized delay instead of re-rolling every tick),
    // the remaining ticks of that delay, and the final gate result actually enforced.
    private static boolean lockZoneWasActive = false;
    private static int     lockMineDelayTicks = 0;
    private static boolean lockMineAllowed     = true;

    // Pause Mining While Moving: sticky per-lock flag, true from the first tick the crosshair
    // reaches the stop zone until the lock itself is dropped/replaced — see BlockAimAssist.java in
    // sb-utilities-x for the full rationale (fixes mining getting re-cancelled by single-tick
    // flicker back out of the zone margin).
    private static boolean lockReachedZone   = false;

    public static void init() {
        toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
            "key.block-aim-assist.aim-assist",
            InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_F4,
            new KeyMapping.Category(Identifier.fromNamespaceAndPath("block-aim-assist", "category"))
        ));

        ClientTickEvents.END_CLIENT_TICK.register(BlockAimAssist::onTick);
        LevelRenderEvents.AFTER_TRANSLUCENT_FEATURES.register(BlockAimAssist::onRender);
    }

    private static void onTick(Minecraft mc) {
        if (cooldownTicks > 0) cooldownTicks--;
        if (oneshotGlobalCooldown > 0) {
            // React the moment the watched block actually breaks instead of always
            // waiting out the full cooldown — keeps re-acquisition snappy on soft
            // blocks while hard blocks still get the full safety-cap wait.
            if (oneshotWatchPos != null && mc.level != null
                    && mc.level.getBlockState(oneshotWatchPos).getBlock() != oneshotWatchBlock) {
                oneshotGlobalCooldown = 0;
            } else {
                oneshotGlobalCooldown--;
            }
        }

        while (toggleKey.consumeClick()) {
            AimAssistConfig.INSTANCE.aimEnabled = !AimAssistConfig.INSTANCE.aimEnabled;
            AimAssistConfig.save();
            lockedTarget   = null;
            lockedFace     = null;
            lockedAimPt    = null;
            lastEyeForFace = null;
            smoothInit     = false;
            cooldownPos            = null;
            cooldownTicks          = 0;
            oneshotGlobalCooldown  = 0;
            oneshotWatchPos        = null;
            oneshotWatchBlock      = null;
            lastBedrockCenter      = null;
            lockReachedZone        = false;
            resetMineGate();
            if (mc.player != null)
                mc.player.sendOverlayMessage(Component.literal(
                    "[Aim Assist] " + (AimAssistConfig.INSTANCE.aimEnabled ? "ON" : "OFF")));
        }

        AimAssistConfig cfg = AimAssistConfig.INSTANCE;
        // Mining Guide is a fully independent on/off from real Aim Assist — when it's the only
        // reason this tick is running (Aim Assist itself off), guideOnly forces visualizer-only
        // behavior further down regardless of aimVisualizerOnlyMode, and skips the breaking/
        // placing/crouching gates below since the guide is meant to show the target up front, not
        // only while already mining.
        boolean guideOnly = !cfg.aimEnabled && cfg.miningGuideEnabled;
        if (!cfg.aimEnabled && !cfg.miningGuideEnabled) return;
        if (mc.player == null || mc.level == null) return;

        // Enforced unconditionally, before any of the early returns below (one-shot's
        // re-acquisition cooldown, the gating-key-release checks, etc.) — those returns would
        // otherwise skip the actual stopDestroyBlock() call during exactly the window this gate
        // most needs to keep mining blocked (e.g. the tick right after One-Shot Mode reaches a
        // target and clears its lock to re-acquire the next one). lockMineAllowed itself is updated
        // further down, once per tick, whenever the state machine actually reaches that point.
        if (cfg.aimRequireLockToMine && !lockMineAllowed) mc.gameMode.stopDestroyBlock();

        if (mc.gui.screen() != null) return;
        // Releasing the gating key drops the lock immediately (not just in bedrock mode)
        // so re-engaging re-picks the current best target instead of resuming the stale
        // one. Also clears the continuity anchor so the fresh pick isn't biased toward
        // wherever the assist was last aiming. Only applies to real Aim Assist — the guide has no
        // such gating, it just always shows the current best target.
        if (!guideOnly) {
            if (cfg.aimOnlyBreaking  && !mc.options.keyAttack.isDown()) { clearLock(); resetMineGate(); lastBedrockCenter = null; return; }
            if (cfg.aimOnlyPlacing   && !mc.options.keyUse.isDown())   { clearLock(); resetMineGate(); lastBedrockCenter = null; return; }
            if (cfg.aimOnlyCrouching && !mc.player.isCrouching())          { clearLock(); resetMineGate(); lastBedrockCenter = null; return; }
        }
        Vec3 eyePos     = mc.player.getEyePosition();
        float currentYaw   = mc.player.getYRot();
        float currentPitch = mc.player.getXRot();

        // Validate existing lock.
        if (lockedTarget != null && !isValidLock(mc, lockedTarget, eyePos, cfg)) {
            cooldownPos   = lockedTarget;
            cooldownTicks = 40;
            lockedTarget  = null;
            lockedFace    = null;
            lockedAimPt   = null;
            smoothInit    = false;
            lockReachedZone = false;
            resetMineGate();
        }
        // Acquire a new lock when we have none (but not during one-shot cooldown).
        if (lockedTarget == null) {
            if (oneshotGlobalCooldown > 0) return;
            lockedTarget = findBestBlock(mc, eyePos, currentYaw, currentPitch, cfg);
            if (lockedTarget != null && cfg.aimOnBedrockOnce) lastBedrockCenter = Vec3.atCenterOf(lockedTarget);
            smoothInit = false;
        }
        if (lockedTarget == null) return;

        // Recompute face when the player has physically moved ≥ 0.15 blocks.
        // Using eye position (not look direction) avoids feedback loops where
        // the aim-assist camera move causes a different face to be selected.
        boolean needFace = lastEyeForFace == null
                        || lastEyeForFace.distanceToSqr(eyePos) > 0.0225; // 0.15^2
        if (needFace) {
            FaceInfo newFace = computeBestVisibleFace(mc, eyePos, lockedTarget, !cfg.aimOnBedrockOnce);
            if (newFace != null) {
                lockedFace     = newFace;
                lastEyeForFace = eyePos;
            }
        }
        if (lockedFace == null) return;

        if (cfg.aimOnBedrockOnce) {
            // Skip the expensive multi-candidate raycast hunt and aim straight at the
            // face centre, but still verify with a single cheap raycast that this
            // exact point is actually the target block and not an adjacent bedrock
            // face — otherwise the crosshair (and the mining it triggers) can land on
            // whatever real block happens to be in the way instead of the ore.
            Vec3 candidate = faceAimPoint(lockedFace);
            var chk = mc.level.clip(new ClipContext(eyePos, candidate,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            boolean clear = chk.getType() != HitResult.Type.BLOCK || chk.getBlockPos().equals(lockedTarget);
            if (clear) {
                lockedAimPt = candidate;
            } else {
                // Face is obstructed — fall back to the full raycast-verified search
                // for this tick rather than aiming through the obstruction.
                FaceInfo verified = computeBestVisibleFace(mc, eyePos, lockedTarget, true);
                Vec3 verifiedPt = verified != null ? findVisiblePoint(mc, eyePos, verified, lockedTarget) : null;
                if (verifiedPt != null) {
                    lockedFace     = verified;
                    lastEyeForFace = eyePos;
                    lockedAimPt    = verifiedPt;
                } else {
                    // Nothing on this block is actually reachable from here (e.g. it's
                    // wedged tight against bedrock) — drop the lock rather than aim at
                    // the obstruction we just detected, and briefly exclude this exact
                    // position so the next scan doesn't just pick it again and loop.
                    cooldownPos    = lockedTarget;
                    cooldownTicks  = 40;
                    lockedTarget   = null;
                    lockedFace     = null;
                    lastEyeForFace = null;
                    lockReachedZone = false;
                    resetMineGate();
                    return;
                }
            }
        } else {
            // Refresh the best visible aim point on the current face.
            lockedAimPt = findVisiblePoint(mc, eyePos, lockedFace, lockedTarget);
            if (lockedAimPt == null) {
                // Face fully occluded — try any other face on this block.
                FaceInfo fallback = computeBestVisibleFace(mc, eyePos, lockedTarget, true);
                if (fallback != null) {
                    lockedFace     = fallback;
                    lastEyeForFace = eyePos;
                    lockedAimPt    = findVisiblePoint(mc, eyePos, lockedFace, lockedTarget);
                }
            }
            if (lockedAimPt == null) {
                // No visible face at all — drop the lock rather than aiming at an unreachable point.
                lockedTarget   = null;
                lockedFace     = null;
                lastEyeForFace = null;
                lockReachedZone = false;
                resetMineGate();
                return;
            }
        }

        // Stop when the crosshair is near lockedAimPt (the best visible point, may be an edge).
        boolean inZone = inStopZone(eyePos, lockedFace, lockedAimPt, currentYaw, currentPitch, cfg.aimStopMargin);
        if (inZone) lockReachedZone = true;

        // "Require Reaching Goal To Mine": blocks mining entirely until the crosshair has been in
        // the stop zone for a randomized delay — mimics a brief human hesitation/confirmation
        // before actually swinging, rather than an instant, frame-perfect start the moment the
        // crosshair lands. Applies regardless of Aim Assist vs. Mining Guide (guideOnly) — the
        // point is to gate mining on having actually reached the suggested spot either way.
        if (cfg.aimRequireLockToMine) {
            if (!inZone) {
                lockZoneWasActive  = false;
                lockMineDelayTicks = 0;
                lockMineAllowed    = false;
            } else if (!lockZoneWasActive) {
                lockZoneWasActive = true;
                int lo = Math.min(cfg.aimRequireLockDelayMinTicks, cfg.aimRequireLockDelayMaxTicks);
                int hi = Math.max(cfg.aimRequireLockDelayMinTicks, cfg.aimRequireLockDelayMaxTicks);
                lockMineDelayTicks = lo + (hi > lo ? rng.nextInt(hi - lo + 1) : 0);
                lockMineAllowed    = lockMineDelayTicks <= 0;
            } else if (lockMineDelayTicks > 0) {
                lockMineDelayTicks--;
                lockMineAllowed = lockMineDelayTicks <= 0;
            } else {
                lockMineAllowed = true;
            }
        } else {
            lockMineAllowed = true;
        }

        // Visualizer-Only mode (whether forced by Mining Guide running standalone, or layered onto
        // a running Aim Assist via its own toggle): everything above (target pick, face, aim point)
        // still runs every tick — that's what the marker is drawn from — but stop here. No camera
        // movement, no one-shot cooldown bookkeeping, no mining-pause side effect; just a "look
        // here" square you aim at yourself. This is the ONLY thing that can happen when Aim Assist
        // itself is off — guideOnly never falls through to any setYRot/setXRot call below.
        if (cfg.aimVisualizerOnlyMode || guideOnly) return;

        if (inZone) {
            if (cfg.aimOnBedrockOnce) {
                oneshotGlobalCooldown = 40; // safety cap — normally cut short as soon as the block breaks
                oneshotWatchPos   = lockedTarget;
                oneshotWatchBlock = mc.level.getBlockState(lockedTarget).getBlock();
                clearLock();
                return;
            } else if (!cfg.aimForCenter) {
                return;
            }
        }

        // Cancel block-break progress while still moving toward the target for the FIRST time —
        // lockReachedZone latches true once inZone first becomes true and stays true for the rest
        // of this lock, so holding the mine key down after reaching it just works.
        if (cfg.aimPauseMining && !lockReachedZone) {
            mc.gameMode.stopDestroyBlock();
        }

        float[] angles  = calcAngles(eyePos, lockedAimPt);
        float trueYaw   = angles[0];
        float truePitch = angles[1];

        // Seed smoothed angles from current look direction on the first locked frame.
        if (!smoothInit) {
            smoothYaw   = currentYaw;
            smoothPitch = currentPitch;
            velYaw      = 0f;
            velPitch    = 0f;
            smoothInit  = true;
        }

        // EMA: smooth the target so residual noise doesn't reach the camera.
        float ts = (float) cfg.aimTargetSmooth;
        smoothYaw   = Mth.wrapDegrees(smoothYaw + Mth.wrapDegrees(trueYaw - smoothYaw) * ts);
        smoothPitch = smoothPitch + (truePitch - smoothPitch) * ts;

        float yawDiff   = Mth.wrapDegrees(smoothYaw - currentYaw);
        float pitchDiff = smoothPitch - currentPitch;

        if (Math.abs(yawDiff) < 0.01f && Math.abs(pitchDiff) < 0.01f) return;

        // Real mouse flicks cover more distance per tick than small precision adjustments — scales
        // the effective speed (interpolation's accel, or the plain lerp fraction below) between
        // Near/Far multipliers based on how much angle is currently left to cover, on top of
        // whatever per-tick ease-out/jitter Humanize already applies.
        float distSpeedMult = 1f;
        if (cfg.aimSpeedDistanceScaling) {
            float maxDiffNow = Math.max(Math.abs(yawDiff), Math.abs(pitchDiff));
            float frac = Mth.clamp(maxDiffNow / (float) Math.max(1.0, cfg.aimSpeedFarDistance), 0f, 1f);
            float nearMult = (float) cfg.aimSpeedNearMultiplier;
            float farMult  = (float) cfg.aimSpeedFarMultiplier;
            if (cfg.aimSpeedInvertDistanceScaling) { float tmp = nearMult; nearMult = farMult; farMult = tmp; }
            distSpeedMult = Mth.lerp(frac, nearMult, farMult);
        }

        if (cfg.aimInterpolation) {
            // Velocity-based interpolation: accelerate toward target, apply friction each tick.
            // Produces natural ease-in / ease-out without a fixed lerp fraction.
            float accel    = (float) cfg.aimInterpolAccel * distSpeedMult;
            float friction = (float) cfg.aimInterpolFriction;
            velYaw   = (velYaw   + yawDiff   * accel) * friction;
            velPitch = (velPitch + pitchDiff * accel) * friction;
            if (cfg.aimHumanize) {
                float varY = (float)(1.0 + (rng.nextDouble() * 2 - 1) * cfg.aimSpeedVar);
                float varP = (float)(1.0 + (rng.nextDouble() * 2 - 1) * cfg.aimSpeedVar);
                float j  = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                float jp = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                mc.player.setYRot(currentYaw + velYaw * varY + j);
                mc.player.setXRot(Mth.clamp(currentPitch + velPitch * varP + jp, -90f, 90f));
            } else {
                mc.player.setYRot(currentYaw + velYaw);
                mc.player.setXRot(Mth.clamp(currentPitch + velPitch, -90f, 90f));
            }
        } else {
            // Inside the dead-zone use the slower centering speed; outside use normal speed.
            float t = inZone ? (float) cfg.aimCenterSpeed
                             : (float)(cfg.aimOnBedrockOnce ? cfg.aimBedrockSpeed : cfg.aimSpeed);
            if (!inZone) t *= distSpeedMult;
            if (cfg.aimHumanize && !inZone) {
                float maxDiff = Math.max(Math.abs(yawDiff), Math.abs(pitchDiff));
                float easeOut = 1f - (float) Math.pow(Math.max(0, 1f - maxDiff / 30f), 2);
                t *= Math.max(0.3f, easeOut);
                t *= (float)(1.0 + (rng.nextDouble() * 2 - 1) * cfg.aimSpeedVar);
                t  = Mth.clamp(t, 0.01f, 1f);
                float j  = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                float jp = (float)(cfg.aimJitter * (rng.nextDouble() * 2 - 1));
                mc.player.setYRot(currentYaw + yawDiff * t + j);
                mc.player.setXRot(Mth.clamp(currentPitch + pitchDiff * t + jp, -90f, 90f));
            } else {
                mc.player.setYRot(currentYaw + yawDiff * t);
                mc.player.setXRot(Mth.clamp(currentPitch + pitchDiff * t, -90f, 90f));
            }
        }
    }

    // ── Visualizer ────────────────────────────────────────────────────────────

    /**
     * Real Aim Assist shows the marker only when its own "Show Visualizer" toggle is on; Mining
     * Guide running standalone (Aim Assist off) always shows it — that marker square IS the entire
     * feature, so there's nothing else for it to toggle.
     */
    private static boolean isVisualizerShowing(AimAssistConfig cfg) {
        if (cfg.aimEnabled) return cfg.aimVisualizerEnabled;
        return cfg.miningGuideEnabled;
    }

    private static void onRender(LevelRenderContext ctx) {
        AimAssistConfig cfg = AimAssistConfig.INSTANCE;
        if (!isVisualizerShowing(cfg) || lockedFace == null) return;
        if (lockedAimPt == null) return;

        Vec3 cam = ctx.gameRenderer().mainCamera().position();
        double m = cfg.aimStopMargin;
        // draw the stop-zone square around the best visible aim point
        // Nudged along the face normal to avoid z-fighting with the block's own rendered surface —
        // the marker is depth-tested on purpose (should hide behind whatever's actually in front of
        // it), so it needs real separation. A smaller epsilon isn't enough at typical mining range:
        // perspective depth-buffer precision degrades with distance, so the marker would lose
        // z-fighting against the block's own face on most frames, reading as "a line is missing"
        // (whichever edge happened to lose that frame) rather than a clean, fully visible square.
        Vec3  c = lockedAimPt.add(lockedFace.normal.scale(0.015));
        Vec3  a = lockedFace.tangentA.scale(m);
        Vec3  b = lockedFace.tangentB.scale(m);

        float[] c1 = rel(c.add(a).add(b),           cam);
        float[] c2 = rel(c.add(a).subtract(b),      cam);
        float[] c3 = rel(c.subtract(a).subtract(b), cam);
        float[] c4 = rel(c.subtract(a).add(b),      cam);

        float lw = cfg.aimVisualizerLineWidth;

        PoseStack matrices = new PoseStack();
        ctx.submitNodeCollector().submitCustomGeometry(matrices, AimAssistEsp.visualizerLinesLayer(), (entry, buf) -> {
            AimAssistEsp.line(buf, entry, c1[0],c1[1],c1[2], c2[0],c2[1],c2[2], 0,220,255, 255, lw);
            AimAssistEsp.line(buf, entry, c2[0],c2[1],c2[2], c3[0],c3[1],c3[2], 0,220,255, 255, lw);
            AimAssistEsp.line(buf, entry, c3[0],c3[1],c3[2], c4[0],c4[1],c4[2], 0,220,255, 255, lw);
            AimAssistEsp.line(buf, entry, c4[0],c4[1],c4[2], c1[0],c1[1],c1[2], 0,220,255, 255, lw);
        });
    }

    private static float[] rel(Vec3 v, Vec3 cam) {
        return new float[]{(float)(v.x - cam.x), (float)(v.y - cam.y), (float)(v.z - cam.z)};
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /** True when the look ray lands within margin of aimPt on the face plane. */
    private static boolean inStopZone(Vec3 eye, FaceInfo face, Vec3 aimPt,
                                      float yaw, float pitch, double margin) {
        Vec3 dir   = lookVector(yaw, pitch);
        double denom = dir.dot(face.normal);
        if (Math.abs(denom) < 1e-6) return false;
        double t = aimPt.subtract(eye).dot(face.normal) / denom;
        if (t <= 0) return false;
        Vec3 hit  = eye.add(dir.scale(t));
        Vec3 diff = hit.subtract(aimPt);
        return Math.abs(diff.dot(face.tangentA)) <= margin
            && Math.abs(diff.dot(face.tangentB)) <= margin;
    }

    /**
     * Returns the first reachable aim point on {@code face}.
     * Candidates are ordered: center → edge midpoints → corners.
     * This ensures we always prefer the most central reachable point and only
     * fall back to corners (which sit near block edges) as a last resort.
     * Each candidate is verified by raycasting to it AND checking that the hit
     * face direction matches — prevents false positives from rays that enter the
     * block from a different side (e.g. going around a corner).
     */
    private static Vec3 findVisiblePoint(Minecraft mc, Vec3 eye, FaceInfo face, BlockPos targetPos) {
        Vec3 n  = face.normal;
        Vec3 ta = face.tangentA, tb = face.tangentB;
        Vec3 c  = face.center.add(n.scale(-0.01)); // 1 cm inside face so the ray from the eye crosses the face boundary
        double me = 0.35; // edge-midpoint offset  (safe distance from block edges)
        double mc_ = 0.28; // corner offset (further from actual block corners than before)
        Vec3[] candidates = {
            // 1. centre — most reliable, try first
            c,
            // 2. edge midpoints — well away from block corners
            c.add(ta.scale(me)),
            c.subtract(ta.scale(me)),
            c.add(tb.scale(me)),
            c.subtract(tb.scale(me)),
            // 3. corners — last resort, kept well inside face boundary
            c.add(ta.scale(mc_)).add(tb.scale(mc_)),
            c.add(ta.scale(mc_)).subtract(tb.scale(mc_)),
            c.subtract(ta.scale(mc_)).add(tb.scale(mc_)),
            c.subtract(ta.scale(mc_)).subtract(tb.scale(mc_)),
        };
        net.minecraft.core.Direction expectedSide = normalToDirection(n);
        for (Vec3 pt : candidates) {
            var hit = mc.level.clip(new ClipContext(eye, pt,
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
            if (hit.getType() != HitResult.Type.BLOCK) continue;
            if (!hit.getBlockPos().equals(targetPos)) continue;
            // Verify the ray entered from the expected face, not around a corner
            if (expectedSide != null && hit.getDirection() != expectedSide) continue;
            return pt;
        }
        return null;
    }

    /** Fast, raycast-free aim point at the given face's centre (nudged 1cm inside the face). */
    private static Vec3 faceAimPoint(FaceInfo face) {
        return face.center.add(face.normal.scale(-0.01));
    }

    private static net.minecraft.core.Direction normalToDirection(Vec3 n) {
        if (n.x > 0.5)  return net.minecraft.core.Direction.EAST;
        if (n.x < -0.5) return net.minecraft.core.Direction.WEST;
        if (n.y > 0.5)  return net.minecraft.core.Direction.UP;
        if (n.y < -0.5) return net.minecraft.core.Direction.DOWN;
        if (n.z > 0.5)  return net.minecraft.core.Direction.SOUTH;
        if (n.z < -0.5) return net.minecraft.core.Direction.NORTH;
        return null;
    }

    /**
     * Picks the face whose outward normal most directly faces the player's eye (highest dot product),
     * restricted to accessible faces (no solid neighbour) that have at least one visible probe point.
     * Falls back to the geometrically nearest accessible face if raycasts all fail.
     * When {@code verifyVisibility} is false, the raycast verification is skipped entirely and the
     * geometrically-best accessible face is returned directly — used in one-shot/bedrock mode, where
     * raycasts are unreliable and skipping them is what keeps target selection fast and responsive.
     */
    private static FaceInfo computeBestVisibleFace(Minecraft mc, Vec3 eye, BlockPos pos, boolean verifyVisibility) {
        double cx = pos.getX() + 0.5, cy = pos.getY() + 0.5, cz = pos.getZ() + 0.5;
        double bx0 = pos.getX(), bx1 = bx0 + 1;
        double by0 = pos.getY(), by1 = by0 + 1;
        double bz0 = pos.getZ(), bz1 = bz0 + 1;

        Vec3 eyeDir = eye.subtract(cx, cy, cz).normalize(); // from block center to eye

        FaceInfo bestVisible  = null;
        double   bestVisDot   = -2;
        FaceInfo bestFallback = null;
        double   bestFbDot    = -2;

        for (int axis = 0; axis < 3; axis++) {
            for (int side : new int[]{-1, 1}) {
                // Only consider faces that are pointing toward the player
                double dot = (axis == 0 ? side * eyeDir.x
                            : axis == 1 ? side * eyeDir.y
                            :             side * eyeDir.z);
                if (dot <= 0) continue; // back face

                // Accessibility: neighbour must not be solid
                int ax = axis == 0 ? side : 0;
                int ay = axis == 1 ? side : 0;
                int az = axis == 2 ? side : 0;
                if (mc.level.getBlockState(pos.offset(ax, ay, az)).isSolid()) continue;

                FaceInfo face = makeFaceInfo(axis, side, cx, cy, cz, bx0, bx1, by0, by1, bz0, bz1);

                if (dot > bestFbDot) { bestFbDot = dot; bestFallback = face; }
                if (!verifyVisibility) continue;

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
            case 0 -> new FaceInfo(new Vec3(side > 0 ? bx1 : bx0, cy, cz),
                                   new Vec3(side, 0, 0),
                                   new Vec3(0, 1, 0), new Vec3(0, 0, 1));
            case 2 -> new FaceInfo(new Vec3(cx, cy, side > 0 ? bz1 : bz0),
                                   new Vec3(0, 0, side),
                                   new Vec3(1, 0, 0), new Vec3(0, 1, 0));
            default -> new FaceInfo(new Vec3(cx, side > 0 ? by1 : by0, cz),
                                    new Vec3(0, side, 0),
                                    new Vec3(1, 0, 0), new Vec3(0, 0, 1));
        };
    }

    private static boolean isValidLock(Minecraft mc, BlockPos pos,
                                       Vec3 eyePos, AimAssistConfig cfg) {
        if (mc.level == null) return false;
        java.util.List<String> ids = new java.util.ArrayList<>(cfg.aimBlocks);
        if (!isTargetBlock(mc.level.getBlockState(pos).getBlock(), cfg, ids)) return false;
        if (eyePos.distanceTo(Vec3.atCenterOf(pos)) > cfg.aimRange) return false;
        Vec3 center = Vec3.atCenterOf(pos);
        var hit = mc.level.clip(new ClipContext(eyePos, center,
                ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
        return hit.getType() != HitResult.Type.BLOCK || hit.getBlockPos().equals(pos);
    }

    private static BlockPos findBestBlock(Minecraft mc, Vec3 eyePos,
                                          float yaw, float pitch, AimAssistConfig cfg) {
        if (cfg.aimOnBedrockOnce) {
            // Raycast-based visibility checks are unreliable this close to bedrock and
            // expensive to run twice — go straight to the loose geometric pass.
            return scanBlocks(mc, eyePos, yaw, pitch, cfg, false);
        }
        // Only blocks where at least one probe point is directly reachable.
        return scanBlocks(mc, eyePos, yaw, pitch, cfg, true);
    }

    private static BlockPos scanBlocks(Minecraft mc, Vec3 eyePos,
                                       float yaw, float pitch, AimAssistConfig cfg,
                                       boolean requireVisible) {
        int r = (int) Math.ceil(cfg.aimRange);
        BlockPos playerBlock = mc.player.blockPosition();
        Vec3  lookDir = lookVector(yaw, pitch);
        double range   = cfg.aimRange;
        double angleScale = range * (30.0 / Math.max(1.0, cfg.aimFov));

        // Build custom aim-target pattern set once before the loop (not per-block).
        java.util.List<String> customAimIds = new java.util.ArrayList<>();
        java.util.Map<String, Integer> customPriorities = new java.util.HashMap<>();
        for (String raw : cfg.aimBlocks) {
            if (raw == null || raw.isBlank()) continue;
            String[] parts = raw.trim().split("\\s+");
            String pat = raw.trim();
            int priority = 0;
            if (parts.length >= 2) {
                try {
                    priority = Integer.parseInt(parts[parts.length - 1]);
                    pat = raw.trim().substring(0, raw.trim().lastIndexOf(parts[parts.length - 1])).trim();
                } catch (NumberFormatException ignored) {}
            }
            customAimIds.add(pat);
            if (priority > 0) customPriorities.put(pat, priority);
        }

        BlockPos best      = null;
        double   bestScore = Double.MAX_VALUE;

        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -r; dy <= r; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    BlockPos pos = playerBlock.offset(dx, dy, dz);
                    var state = mc.level.getBlockState(pos);
                    if (!isTargetBlock(state.getBlock(), cfg, customAimIds)) continue;
                    if (state.getDestroySpeed(mc.level, pos) < 0) continue;
                    if (pos.equals(cooldownPos) && cooldownTicks > 0) continue;

                    Vec3  center = Vec3.atCenterOf(pos);
                    double dist   = eyePos.distanceTo(center);
                    if (dist > range) continue;

                    Vec3  dir = center.subtract(eyePos).normalize();
                    double dot = lookDir.dot(dir);

                    // Hard FOV cutoff — skip blocks beyond the configured angle entirely.
                    if (!cfg.aimOnBedrockOnce) {
                        double angleDeg = Math.toDegrees(Math.acos(Math.max(-1.0, Math.min(1.0, dot))));
                        if (angleDeg > cfg.aimFov) continue;
                    }

                    FaceInfo face = computeBestVisibleFace(mc, eyePos, pos, requireVisible);
                    if (face == null) continue;

                    if (requireVisible) {
                        if (findVisiblePoint(mc, eyePos, face, pos) == null) continue;
                    }
                    // Reject if another block sits directly between the eye and the actual point
                    // that would be aimed at — this is what stops the assist from locking onto
                    // blocks behind a wall or around a corner.
                    //
                    // Strict pass (requireVisible=true, normal mode): checked against
                    // faceAimPoint(face) rather than the block's overall center, since
                    // computeBestVisibleFace picks the geometrically best-facing ACCESSIBLE face
                    // purely by angle with zero visibility check of its own — a center-only check
                    // could pass (block center technically visible) while the specific point
                    // actually aimed at is behind a different obstruction the center-ray never
                    // passes through.
                    //
                    // Loose pass (requireVisible=false, One-Shot Mode near bedrock): deliberately
                    // kept on the OLD center check instead. This pass's whole reason to exist is
                    // that per-face raycast verification is unreliable in bedrock-adjacent geometry
                    // (see the class docs above) — checking against the exact faceAimPoint here
                    // reintroduced that same unreliability from a different angle, rejecting
                    // legitimate candidates and leaving One-Shot stuck on its last target instead of
                    // advancing. The center check is coarser but was never the actual source of the
                    // "aiming through a block" reports; it's what needs to stay loose here.
                    Vec3 checkPoint = requireVisible ? faceAimPoint(face) : center;
                    var cr = mc.level.clip(new ClipContext(eyePos, checkPoint,
                            ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, mc.player));
                    if (cr.getType() == HitResult.Type.BLOCK
                            && !cr.getBlockPos().equals(pos)) continue;

                    // In bedrock mode the player is looking at bedrock, not the target, so
                    // angle-from-look is a poor proxy for "close to the last target" (bedrock
                    // fills the whole view near-uniformly) — continuity is scored by actual world
                    // distance to the last target instead. But that alone never penalizes a
                    // candidate that's spatially near yet requires a big camera swing to reach
                    // (e.g. behind or far off to the side), so a genuine angular-distance term
                    // (same formula as normal mode) is added back in too, so the assist still
                    // prefers whichever reachable block needs the SMALLEST camera movement, not
                    // just proximity in world-space to wherever it last was.
                    // In normal mode: (1-dot) is 0 dead-centre, 1 at 90°, 2 directly behind.
                    double anglePenalty;
                    if (cfg.aimOnBedrockOnce) {
                        double continuityPenalty = lastBedrockCenter != null
                            ? center.distanceTo(lastBedrockCenter) * cfg.aimBedrockContinuity
                            : 0.0;
                        double swingPenalty = (1.0 - dot) * angleScale;
                        anglePenalty = continuityPenalty + swingPenalty;
                    } else {
                        anglePenalty = (1.0 - dot) * angleScale;
                    }
                    double priorityBonus = getBlockPriority(state.getBlock(), cfg, customPriorities) * (range / 10.0);
                    double randomNoise   = cfg.aimPickRandomness > 0 ? rng.nextDouble() * range * cfg.aimPickRandomness : 0.0;
                    double score         = dist + anglePenalty - priorityBonus + randomNoise;

                    if (score < bestScore) { bestScore = score; best = pos; }
                }
            }
        }
        return best;
    }

    private static boolean isTargetBlock(Block block, AimAssistConfig cfg,
                                          java.util.List<String> customAimIds) {
        if (block instanceof AirBlock || block instanceof LiquidBlock) return false;
        if (cfg.aimTargetAll) return true;
        if (cfg.aimTargetSpawner       && block == Blocks.SPAWNER)                                                        return true;
        if (cfg.aimTargetChest         && block == Blocks.CHEST)                                                           return true;
        if (cfg.aimTargetTrappedChest  && block == Blocks.TRAPPED_CHEST)                                                   return true;
        if (cfg.aimTargetEnderChest    && block == Blocks.ENDER_CHEST)                                                     return true;
        if (cfg.aimTargetBarrel        && block == Blocks.BARREL)                                                          return true;
        if (cfg.aimTargetDiamond       && (block == Blocks.DIAMOND_ORE     || block == Blocks.DEEPSLATE_DIAMOND_ORE))     return true;
        if (cfg.aimTargetEmerald       && (block == Blocks.EMERALD_ORE     || block == Blocks.DEEPSLATE_EMERALD_ORE))     return true;
        if (cfg.aimTargetGold          && (block == Blocks.GOLD_ORE        || block == Blocks.DEEPSLATE_GOLD_ORE))        return true;
        if (cfg.aimTargetIron          && (block == Blocks.IRON_ORE        || block == Blocks.DEEPSLATE_IRON_ORE))        return true;
        if (cfg.aimTargetCoal          && (block == Blocks.COAL_ORE        || block == Blocks.DEEPSLATE_COAL_ORE))        return true;
        if (cfg.aimTargetLapis         && (block == Blocks.LAPIS_ORE       || block == Blocks.DEEPSLATE_LAPIS_ORE))       return true;
        if (cfg.aimTargetRedstone      && (block == Blocks.REDSTONE_ORE    || block == Blocks.DEEPSLATE_REDSTONE_ORE))    return true;
        if (cfg.aimTargetAncientDebris && block == Blocks.ANCIENT_DEBRIS)                                                  return true;
        if (cfg.aimTargetObsidian      && (block == Blocks.OBSIDIAN        || block == Blocks.CRYING_OBSIDIAN))            return true;
        if (!customAimIds.isEmpty()) {
            String id   = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
            String name = block.getName().getString().toLowerCase();
            for (String pat : customAimIds) if (AimAssistConfig.matchesBlock(id, name, pat)) return true;
        }
        return false;
    }

    private static int getBlockPriority(Block block, AimAssistConfig cfg,
                                         java.util.Map<String, Integer> customPriorities) {
        if (cfg.aimTargetSpawner       && block == Blocks.SPAWNER)                                                      return cfg.aimPrioritySpawner;
        if (cfg.aimTargetChest         && block == Blocks.CHEST)                                                         return cfg.aimPriorityChest;
        if (cfg.aimTargetTrappedChest  && block == Blocks.TRAPPED_CHEST)                                                 return cfg.aimPriorityTrappedChest;
        if (cfg.aimTargetEnderChest    && block == Blocks.ENDER_CHEST)                                                   return cfg.aimPriorityEnderChest;
        if (cfg.aimTargetBarrel        && block == Blocks.BARREL)                                                        return cfg.aimPriorityBarrel;
        if (cfg.aimTargetDiamond       && (block == Blocks.DIAMOND_ORE     || block == Blocks.DEEPSLATE_DIAMOND_ORE))   return cfg.aimPriorityDiamond;
        if (cfg.aimTargetEmerald       && (block == Blocks.EMERALD_ORE     || block == Blocks.DEEPSLATE_EMERALD_ORE))   return cfg.aimPriorityEmerald;
        if (cfg.aimTargetGold          && (block == Blocks.GOLD_ORE        || block == Blocks.DEEPSLATE_GOLD_ORE))      return cfg.aimPriorityGold;
        if (cfg.aimTargetIron          && (block == Blocks.IRON_ORE        || block == Blocks.DEEPSLATE_IRON_ORE))      return cfg.aimPriorityIron;
        if (cfg.aimTargetCoal          && (block == Blocks.COAL_ORE        || block == Blocks.DEEPSLATE_COAL_ORE))      return cfg.aimPriorityCoal;
        if (cfg.aimTargetLapis         && (block == Blocks.LAPIS_ORE       || block == Blocks.DEEPSLATE_LAPIS_ORE))     return cfg.aimPriorityLapis;
        if (cfg.aimTargetRedstone      && (block == Blocks.REDSTONE_ORE    || block == Blocks.DEEPSLATE_REDSTONE_ORE))  return cfg.aimPriorityRedstone;
        if (cfg.aimTargetAncientDebris && block == Blocks.ANCIENT_DEBRIS)                                                return cfg.aimPriorityAncientDebris;
        if (cfg.aimTargetObsidian      && (block == Blocks.OBSIDIAN        || block == Blocks.CRYING_OBSIDIAN))         return cfg.aimPriorityObsidian;
        String id   = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).toString();
        String name = block.getName().getString().toLowerCase();
        for (java.util.Map.Entry<String, Integer> e : customPriorities.entrySet())
            if (AimAssistConfig.matchesBlock(id, name, e.getKey())) return e.getValue();
        return 0;
    }

    public static boolean hasLock() { return lockedTarget != null; }

    /** Returns the block name currently locked onto (e.g. "diamond_ore"), or null if no lock. */
    public static String getLockedBlockId(Minecraft mc) {
        if (lockedTarget == null || mc.level == null) return null;
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK
                .getKey(mc.level.getBlockState(lockedTarget).getBlock()).getPath();
    }

    /**
     * Deliberately does NOT reset the "Require Reaching Goal To Mine" gate state
     * (lockZoneWasActive/lockMineDelayTicks/lockMineAllowed) — this is also called the instant
     * One-Shot Mode reaches a target (to clear the lock and re-acquire the next one), which is
     * exactly the moment that gate's delay needs to keep counting down rather than being wiped back
     * to "allowed". Call sites that genuinely abandon/invalidate a target (not "successfully
     * reached it") reset those three fields explicitly themselves instead.
     */
    private static void clearLock() {
        lockedTarget   = null;
        lockedFace     = null;
        lockedAimPt    = null;
        lastEyeForFace = null;
        smoothInit     = false;
    }

    private static void resetMineGate() {
        lockZoneWasActive  = false;
        lockMineDelayTicks = 0;
        lockMineAllowed    = false;
    }

    private static Vec3 lookVector(float yaw, float pitch) {
        float yr   = (float) Math.toRadians(yaw);
        float pr   = (float) Math.toRadians(pitch);
        float cosP = Mth.cos(-pr);
        return new Vec3(-Mth.sin(yr) * cosP, -Mth.sin(pr), Mth.cos(yr) * cosP);
    }

    private static float[] calcAngles(Vec3 from, Vec3 to) {
        double dx = to.x - from.x, dy = to.y - from.y, dz = to.z - from.z;
        double h  = Math.sqrt(dx * dx + dz * dz);
        return new float[]{
            (float) Math.toDegrees(Math.atan2(dz, dx)) - 90f,
            (float) -Math.toDegrees(Math.atan2(dy, h))
        };
    }
}
