package com.thormod.client;

import com.thormod.deadpool.Injury;
import com.thormod.deadpool.Injury.Parts;
import net.minecraft.util.Mth;

/** Keyframed animations for the six-part body: the opening scene, then living with the injury. */
public final class Poses {
    // The iron golem's shoulders and arm length in blocks, so its hands really are on the player.
    private static final float GOLEM_SHOULDER = 1.94F, GOLEM_ARM = 1.68F;

    static float ease(float a, float b, float t) {
        float k = Mth.clamp((t - a) / (b - a), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /** How far the golem has swung its arms up from hanging, in radians. */
    static float golemArm(float t, int pop) {
        return 1.15F * ease(2, 14, t) + 0.75F * ease(18, 34, t) - 1.0F * ease(pop + 4, pop + 14, t);
    }

    /** @param distance horizontal distance to the attacker, used where its hands hold the player */
    public static Rig.Pose get(Injury kind, float age, float walk, float moving, float growth, float distance) {
        if (age < kind.scene) return scene(kind, age, distance);
        Rig.Pose after = after(kind, age - kind.scene, walk, moving, growth);
        float blend = ease(0, 12, age - kind.scene);
        return blend >= 1 ? after : Rig.Pose.mix(scene(kind, kind.scene, distance), after, blend);
    }

    private static Rig.Pose scene(Injury kind, float t, float distance) {
        Rig.Pose p = new Rig.Pose();
        float wriggle = Mth.sin(t * 0.55F);
        float grabbed = ease(2, 12, t);
        float pulled = ease(kind.pop * 0.45F, Math.max(1, kind.pop), t);
        float freed = ease(kind.pop, kind.pop + 10, t);
        switch (kind.move) {
            case HOIST -> { // carried in both golem hands while the legs stay on the ground
                float arm = golemArm(t, kind.pop);
                float held = grabbed * (1 - ease(kind.pop + 6, kind.pop + 14, t));
                float hands = GOLEM_SHOULDER - GOLEM_ARM * Mth.cos(arm);
                p.hip = Mth.lerp(held, 0.7F - 0.45F * freed, hands - 0.35F);
                p.fwd = held * (distance - GOLEM_ARM * Mth.sin(arm) * 0.97F);
                p.head = -0.3F * grabbed;
                p.rax = -0.5F * held + wriggle * 0.4F * held; p.lax = -0.5F * held - wriggle * 0.4F * held;
                p.raz = 0.9F * held; p.laz = -0.9F * held;
                p.rlx = wriggle * 0.3F * (1 - pulled); p.llx = -p.rlx;
                p.pitch = 90 * ease(kind.pop + 4, kind.pop + 14, t);
            }
            case TUG -> { // a tug of war over one arm
                p.spine = 0.1F * grabbed - 0.35F * pulled;
                float held = -1.5F * grabbed + wriggle * 0.1F * grabbed;
                if (kind.lost(Parts.RIGHT_ARM)) { p.rax = held; p.lax = -0.6F * grabbed; }
                else { p.lax = held; p.rax = -0.6F * grabbed; }
                p.rlx = -0.3F * grabbed; p.llx = 0.4F * grabbed;
                p.head = -0.25F * pulled;
                p.fwd = 0.1F * grabbed - 0.3F * freed;
                p.hip = 0.7F - 0.45F * freed; p.pitch = -20 * freed;
            }
            case CHOP -> { // kneeling, arm held out, one big swing
                p.hip = 0.7F - 0.3F * grabbed;
                p.rlx = -1.3F * grabbed; p.llx = 1.3F * grabbed;
                if (kind.lost(Parts.RIGHT_ARM)) p.raz = 1.5F * grabbed; else p.laz = -1.5F * grabbed;
                p.head = 0.3F * grabbed;
                p.roll = (kind.lost(Parts.RIGHT_ARM) ? -10 : 10) * freed;
            }
            case COLLAR -> { // hoisted by the collar, legs kicking
                float up = ease(4, 18, t) - ease(kind.scene - 14, kind.scene - 2, t);
                p.hip = 0.7F + 0.3F * up;
                p.fwd = 0.1F * up;
                p.head = -0.2F * grabbed;
                p.raz = 0.3F + 0.6F * ease(30, 40, t); p.laz = -p.raz;
                p.rax = -0.8F * grabbed; p.lax = -0.8F * grabbed;
                p.rlx = wriggle * 0.7F * up; p.llx = -wriggle * 0.7F * up;
            }
            case HEAD_PULL -> { // lifted by the head
                p.hip = 0.7F + 0.45F * ease(12, 34, t) - 0.9F * freed;
                p.rax = -0.3F; p.lax = -0.3F;
                p.raz = 0.4F * grabbed + wriggle * 0.2F; p.laz = -p.raz;
                p.rlx = wriggle * 0.4F * grabbed; p.llx = -p.rlx;
            }
            case HEAD_THROW -> { // snatched from above
                p.hip = 0.7F + 0.35F * ease(14, 34, t) - 0.6F * freed;
                p.spine = -0.15F * grabbed;
                p.rax = -2.8F * grabbed + wriggle * 0.25F; p.lax = -2.8F * grabbed - wriggle * 0.25F;
                p.rlx = wriggle * 0.5F * pulled; p.llx = -p.rlx;
            }
            case SWALLOW -> { // flailing inside the slime, curled up and floating
                float in = ease(8, 22, t);
                p.hip = 0.7F + 0.1F * in + 0.05F * wriggle * in;
                p.pitch = 20 * in; p.roll = 12 * wriggle * in;
                p.rax = -1.8F * in + wriggle * 0.6F; p.lax = -1.8F * in - wriggle * 0.6F;
                p.rlx = -0.9F * in + wriggle * 0.3F; p.llx = -0.9F * in - wriggle * 0.3F;
            }
            case TOSS -> { // launched, one somersault, hard landing
                float air = ease(4, kind.scene - 6, t);
                p.hip = 0.7F + 1.6F * Mth.sin(air * Mth.PI) - 0.45F * ease(kind.scene - 10, kind.scene - 4, t);
                p.pitch = -360 * air;
                p.rax = -2.4F; p.lax = -2.4F; p.raz = 0.7F; p.laz = -0.7F;
                p.rlz = 0.3F; p.llz = -0.3F;
            }
            case LEVITATE -> { // drifting upward, then dropped
                float up = ease(4, 40, t) - ease(kind.pop - 4, kind.pop + 6, t);
                p.hip = 0.7F + 1.4F * up - 0.45F * freed;
                p.roll = Mth.sin(t * 0.12F) * 12 * up;
                p.raz = 0.8F * up; p.laz = -0.8F * up;
                p.rlx = 0.25F * wriggle * up; p.llx = -p.rlx;
            }
            case SQUISH -> {
                float k = ease(17, 21, t);
                p.rax = -2.6F * grabbed * (1 - k); p.lax = p.rax;
                p.pitch = -90 * k; p.hip = 0.7F - 0.57F * k;
                p.raz = 1.4F * k; p.laz = -1.4F * k; p.rlz = 0.4F * k; p.llz = -0.4F * k;
            }
            case SWARM -> { // hopping about, swatting at it
                float hop = Math.abs(Mth.sin(t * 0.4F)) * (1 - freed);
                p.hip = 0.7F + 0.18F * hop - 0.3F * freed;
                p.rax = -0.8F + Mth.sin(t * 0.9F) * 0.9F; p.lax = -0.8F - Mth.sin(t * 0.9F) * 0.9F;
                p.raz = 0.6F; p.laz = -0.6F;
                p.rlx = Mth.sin(t * 0.4F) * 0.6F; p.llx = -p.rlx;
                p.head = 0.35F;
            }
            case SHOT -> {
                float hit = ease(kind.pop - 2, kind.pop + 2, t);
                p.spine = -0.3F * hit;
                p.hip = 0.7F - 0.25F * ease(kind.pop, kind.pop + 8, t);
                p.rax = -1.5F * hit; p.lax = -1.5F * hit; p.raz = 0.8F * hit; p.laz = -0.8F * hit;
                p.rlx = 0.5F * hit; p.llx = -0.4F * hit;
            }
            case DRAG -> { // knocked onto the back and pulled by one leg
                float down = ease(3, 14, t);
                p.pitch = -88 * down; p.hip = 0.7F - 0.57F * down;
                p.fwd = 0.15F * pulled * (1 - freed);
                p.llx = -0.5F * grabbed; p.rlx = -0.3F + wriggle * 0.4F;
                p.rax = -2.6F + wriggle * 0.4F; p.lax = -2.6F - wriggle * 0.4F;
                p.head = 0.4F;
            }
            case MELT -> { // sinking as the legs go soft
                p.hip = 0.7F - 0.47F * ease(8, kind.pop, t);
                p.rlz = 0.25F * grabbed; p.llz = -0.25F * grabbed;
                p.rax = -2.6F + wriggle * 0.4F; p.lax = -2.6F - wriggle * 0.4F;
                p.raz = 0.4F; p.laz = -0.4F;
                p.head = -0.3F;
            }
            case POP -> {
                float k = ease(0, 8, t);
                p.hip = 0.7F + 0.6F * Mth.sin(k * Mth.PI) - 0.5F * k;
                p.pitch = -90 * k;
            }
            case FALL -> {
                float k = ease(0, 6, t);
                p.hip = 0.7F - 0.47F * k;
                p.rlz = 1.3F * k; p.llz = -1.3F * k; p.rlx = -0.5F * k;
                p.spine = 0.4F * k;
                p.rax = -1.2F * k; p.lax = -1.2F * k; p.head = -0.3F * k;
            }
            case ROAST -> { // flailing, then stop, drop and roll
                float drop = ease(14, 24, t);
                p.rax = -2.6F + Mth.sin(t * 0.9F) * 0.8F; p.lax = -2.6F - Mth.sin(t * 0.9F) * 0.8F;
                p.raz = 0.6F; p.laz = -0.6F;
                p.rlx = wriggle * 0.7F; p.llx = -wriggle * 0.7F;
                p.pitch = -85 * drop;
                p.roll = drop * Mth.sin((t - 14) * 0.3F) * 70;
                p.hip = 0.7F - 0.5F * drop;
            }
            case DROWN -> { // hands to the throat, then down
                float down = ease(18, kind.scene, t);
                p.rax = -1.9F; p.lax = -1.9F; p.raz = -0.55F; p.laz = 0.55F;
                p.head = -0.35F;
                p.hip = 0.7F - 0.4F * down; p.pitch = 40 * down;
                p.rlx = -1.0F * down; p.llx = 0.8F * down;
            }
            case FREEZE -> { // shivering to a standstill
                float stiff = 1 - ease(10, 36, t);
                float shiver = Mth.sin(t * 1.9F) * stiff;
                p.rax = -0.9F + shiver * 0.08F; p.lax = -0.9F - shiver * 0.08F;
                p.raz = -0.4F; p.laz = 0.4F;
                p.head = 0.35F; p.spine = 0.2F; p.roll = shiver * 2; p.hip = 0.68F;
            }
            case ZAP -> {
                float jolt = Mth.sin(t * 2.6F), jolt2 = Mth.sin(t * 2.0F + 1);
                p.rax = -1.6F + jolt * 0.6F; p.lax = -1.6F + jolt2 * 0.6F; p.raz = 1.0F; p.laz = -1.0F;
                p.rlx = jolt2 * 0.35F; p.llx = -jolt * 0.35F;
                p.head = -0.4F; p.spine = -0.2F;
                float down = ease(kind.scene - 12, kind.scene, t);
                p.pitch = -88 * down; p.hip = 0.7F - 0.55F * down;
            }
            case DIZZY, KNOCK -> { // wobble, sit, slump
                float down = ease(8, kind.scene, t);
                p.roll = Mth.sin(t * 0.25F) * 14 * (1 - down);
                p.hip = 0.7F - 0.45F * down;
                p.rlx = -1.45F * down; p.llx = -1.45F * down; p.rlz = 0.15F * down; p.llz = -0.15F * down;
                p.head = 0.45F * down; p.spine = 0.2F * down;
                p.rax = -0.3F; p.lax = -0.3F;
            }
        }
        return p;
    }

    private static Rig.Pose after(Injury kind, float t, float walk, float moving, float growth) {
        Rig.Pose p = new Rig.Pose();
        float breath = Mth.sin(t * 0.12F);
        if (kind.move == Injury.Move.SQUISH) return scene(kind, kind.scene, 0);
        if (kind.limp()) { // only seen while getting back up
            p.pitch = -90; p.hip = 0.14F; p.raz = 0.5F; p.laz = -0.5F;
            return p;
        }
        if (kind.crawls()) { // army crawl: one arm reaches as the other pulls
            float c = walk * 3.0F;
            float s = Mth.sin(c) * moving;
            p.pitch = 84;
            p.hip = 0.2F + 0.04F * Math.abs(Mth.cos(c)) * moving + breath * 0.006F;
            p.roll = s * 9;
            p.spine = -0.12F;
            p.head = -1.15F + breath * 0.05F;
            p.headTurn = s * 0.12F;
            if (moving < 0.1F) { // propped up on both arms, catching breath
                p.rax = -1.9F; p.lax = -1.9F; p.spine = -0.3F - breath * 0.04F;
            } else {
                p.rax = -2.45F - 0.6F * s; p.lax = -2.45F + 0.6F * s;
            }
            p.raz = 0.25F; p.laz = -0.25F;
            p.rlz = 0.12F; p.llz = -0.12F;
            p.rlx = 0.04F + 0.12F * s; p.llx = 0.04F - 0.12F * s;
            if (kind.move == Injury.Move.FALL) { // legs splayed until they set
                p.rlz = 0.12F + 0.9F * (1 - growth); p.llz = -p.rlz;
            }
            return p;
        }
        float step = Mth.sin(walk * 2.4F) * moving;
        p.rlx = step * 0.7F; p.llx = -step * 0.7F;
        p.rax = -step * 0.5F; p.lax = step * 0.5F;
        p.raz = 0.07F; p.laz = -0.07F;
        p.head = 0.05F + breath * 0.03F;
        if (kind.lost(Parts.LEGS)) { // hopping on the good leg
            float hop = Math.abs(Mth.sin(walk * 3.2F)) * moving;
            p.hip = 0.7F + 0.2F * hop;
            p.spine = 0.12F;
            p.raz = 0.85F; p.laz = -0.85F;
            p.rax = -0.2F - 0.4F * hop; p.lax = -0.2F - 0.4F * hop;
            p.rlx = -0.25F * hop; p.llx = -0.25F * hop;
        } else if (kind.lost(Parts.ARMS)) {
            p.spine = 0.14F;
            p.head = 0.25F + breath * 0.05F;
            if (!kind.lost(Parts.LEFT_ARM)) { // the good arm reaches across to the gap
                p.lax = -0.9F; p.laz = 0.65F; p.headTurn = 0.4F;
            } else if (!kind.lost(Parts.RIGHT_ARM)) {
                p.rax = -0.9F; p.raz = -0.65F; p.headTurn = -0.4F;
            }
        } else if (kind.move == Injury.Move.FREEZE) {
            return Rig.Pose.mix(scene(kind, kind.scene, 0), p, ease(0.6F, 1, growth));
        } else { // hunched and tired
            p.spine = 0.25F * (1 - growth);
        }
        return p;
    }
}
