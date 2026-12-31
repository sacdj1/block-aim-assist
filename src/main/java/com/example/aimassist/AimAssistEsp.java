package com.example.aimassist;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;

/** Self-contained thick-line quad rendering for the aim-assist visualizer — no dependency on any other mod. */
final class AimAssistEsp {
    private AimAssistEsp() {}

    // Built on Minecraft's own existing DEBUG_QUADS pipeline (translucent POSITION_COLOR
    // quads) rather than a hand-rolled custom pipeline — 26.2 restructured the low-level
    // pipeline builder around GPU pipeline-state objects (DepthStencilState/ColorTargetState/
    // BindGroupLayout) that would need real in-game verification to get right.
    private static final RenderType VISUALIZER_QUADS = RenderType.create(
        "block_aim_assist_visualizer_quads",
        RenderSetup.builder(RenderPipelines.DEBUG_QUADS).createRenderSetup()
    );

    static RenderType visualizerLinesLayer() {
        return VISUALIZER_QUADS;
    }

    static void line(VertexConsumer buf, PoseStack.Pose entry,
                     float x1, float y1, float z1,
                     float x2, float y2, float z2,
                     int r, int g, int b, int a, float lw) {
        float dx = x2 - x1, dy = y2 - y1, dz = z2 - z1;
        float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (len == 0) return;
        float ldx = dx / len, ldy = dy / len, ldz = dz / len;

        // Perpendicular = lineDir × viewDir, giving a direction perpendicular to the line
        // in screen space. Vertices are camera-relative so the midpoint is the view
        // direction from the camera.
        float mx = (x1 + x2) * 0.5f, my = (y1 + y2) * 0.5f, mz = (z1 + z2) * 0.5f;
        float vlen = (float) Math.sqrt(mx * mx + my * my + mz * mz);
        float vx, vy, vz;
        if (vlen < 1e-6f) { vx = 0; vy = 1; vz = 0; }
        else { vx = mx / vlen; vy = my / vlen; vz = mz / vlen; }
        float nx = ldy * vz - ldz * vy;
        float ny = ldz * vx - ldx * vz;
        float nz = ldx * vy - ldy * vx;
        float nlen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (nlen < 1e-4f) {
            // Line direction is (nearly) parallel to the view direction — lineDir × viewDir
            // degenerates toward zero, and the old fallback of a hardcoded (1,0,0) axis wasn't
            // guaranteed to be perpendicular to the line either, producing a near-zero-width
            // (effectively invisible) quad for that specific edge. Mainly shows up at grazing view
            // angles where one or two edges of the visualizer square end up pointing nearly
            // straight at/away from the camera while the others don't — why only SOME lines
            // vanished, not all of them. Cross with world-up instead (or world-right if the line
            // itself is ~vertical) to guarantee a valid perpendicular regardless of viewing angle.
            float rx = 0, ry = 1, rz = 0;
            if (Math.abs(ldy) > 0.99f) { rx = 1; ry = 0; rz = 0; }
            nx = ldy * rz - ldz * ry;
            ny = ldz * rx - ldx * rz;
            nz = ldx * ry - ldy * rx;
            nlen = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        }
        nx /= nlen; ny /= nlen; nz /= nlen;

        // Camera-facing quad instead of a GL_LINES segment + per-vertex "line width"
        // attribute — some rendering-batching mods silently drop that attribute, collapsing
        // every configured width down to hairline. Real triangle geometry has no such
        // attribute to lose.
        float half = Math.max(0.006f, lw * 0.01f);
        float ox = nx * half, oy = ny * half, oz = nz * half;

        buf.addVertex(entry, x1 - ox, y1 - oy, z1 - oz).setColor(r, g, b, a);
        buf.addVertex(entry, x1 + ox, y1 + oy, z1 + oz).setColor(r, g, b, a);
        buf.addVertex(entry, x2 + ox, y2 + oy, z2 + oz).setColor(r, g, b, a);
        buf.addVertex(entry, x2 - ox, y2 - oy, z2 - oz).setColor(r, g, b, a);
    }
}
