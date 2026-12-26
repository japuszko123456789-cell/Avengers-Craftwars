package com.thormod.client;

import com.thormod.deadpool.Injury;
import com.thormod.deadpool.Injury.Parts;
import net.minecraft.util.Mth;

/** Keyframed animations for the maimed player: the opening scene, then living with the injury. */
public final class Poses {

    static float ease(float a, float b, float t) {
        float k = Mth.clamp((t - a) / (b - a), 0, 1);
        return k * k * (3 - 2 * k);
    }

    /**
     * @param age     ticks since the lethal hit
     * @param walk    distance walked, drives the crawl cycle
     * @param moving  0..1
     * @param growth  0..1 regrowth of the lost parts
     */
    public static Rig.Pose get(Injury kind, float age, float walk, float moving, float growth) {
        if (age < kind.scene) return scene(kind, age);
        Rig.Pose after = after(kind, age - kind.scene, walk, moving, growth);
        float blend = ease(0, 12, age - kind.scene);
        return blend >= 1 ? after : Rig.Pose.mix(scene(kind, kind.scene), after, blend);
    }

    private static Rig.Pose scene(Injury kind, float t) {
        Rig.Pose p = new Rig.Pose();
        float shake = Mth.sin(t * 2.3F);
        float fight = Mth.sin(t * 0.9F);
        float grabbed = ease(2, 12, t);
        float pulled = ease(kind.pop * 0.45F, Math.max(1, kind.pop), t);
        float freed = ease(kind.pop, kind.pop + 10, t);
        switch (kind) {
            case HALVED -> { // hoisted overhead by the chest while the legs stay put
                p.hip = 0.7F + 1.0F * ease(8, 24, t) + 0.25F * pulled - 1.5F * freed;
                p.pitch = -8 * grabbed + 100 * freed;
                p.spine = -0.25F * pulled;
                p.head = -0.5F * grabbed + shake * 0.12F * pulled;
                p.rax = -0.4F + fight * 0.9F; p.lax = -0.4F - fight * 0.9F;
                p.raz = 0.9F; p.laz = -0.9F; p.rel = -0.5F; p.lel = -0.5F;
                p.rlx = fight * 0.5F * (1 - pulled); p.llx = -p.rlx;
                p.rkn = 0.5F * (1 - pulled); p.lkn = 0.5F * (1 - pulled);
            }
            case ZOMBIE_BITE -> { // arm held out and chewed, body hauled back against it
                p.spine = 0.2F * grabbed - 0.5F * pulled;
                p.rax = -1.5F * grabbed + shake * 0.12F * grabbed;
                p.rel = -0.2F; p.raz = 0.05F;
                p.lax = -0.9F * grabbed + fight * 0.6F; p.lel = -0.9F;
                p.head = 0.25F * grabbed - 0.6F * pulled + shake * 0.1F;
                p.headTurn = 0.4F * grabbed + fight * 0.2F;
                p.rlx = -0.35F * grabbed; p.llx = 0.45F * grabbed; p.lkn = 0.5F * grabbed;
                p.pitch = -14 * pulled - 20 * freed;
                p.hip = 0.7F - 0.45F * freed;
            }
            case HEADLESS -> { // lifted by the head, legs dangling
                p.hip = 0.7F + 0.75F * ease(10, 34, t) - 1.3F * freed;
                p.head = -0.15F + shake * 0.08F;
                p.rax = -2.7F * grabbed + fight * 0.2F; p.lax = -2.7F * grabbed - fight * 0.2F;
                p.rel = -1.1F * grabbed; p.lel = -1.1F * grabbed;
                p.raz = -0.2F; p.laz = 0.2F;
                p.rlx = fight * 0.6F; p.llx = -fight * 0.6F;
                p.rkn = 0.6F + shake * 0.3F; p.lkn = 0.6F - shake * 0.3F;
            }
            case BOTH_ARMS -> { // choked off the ground with one hand, then the axe
                p.hip = 0.7F + 0.6F * ease(4, 18, t) - 0.95F * ease(kind.scene - 14, kind.scene - 2, t);
                p.head = -0.4F * grabbed + shake * 0.08F;
                p.spine = 0.1F * fight;
                float free = ease(30, 40, t); // hands tear at the grip until the axe swings
                p.rax = Mth.lerp(free, -2.2F * grabbed + shake * 0.15F, -0.6F);
                p.lax = Mth.lerp(free, -2.2F * grabbed - shake * 0.15F, -0.6F);
                p.rel = -1.4F * (1 - free); p.lel = -1.4F * (1 - free);
                p.raz = 0.9F * free; p.laz = -0.9F * free;
                p.rlx = fight * 0.9F; p.llx = -fight * 0.9F;
                p.rkn = 0.8F + fight * 0.5F; p.lkn = 0.8F - fight * 0.5F;
                float hit = ease(kind.pop, kind.pop + 3, t) - ease(kind.pop + 3, kind.pop + 9, t)
                        + ease(kind.pop + 18, kind.pop + 21, t) - ease(kind.pop + 21, kind.pop + 27, t);
                p.roll = hit * 14;
            }
            case CHOPPED_ARM -> { // forced to the knees, arm stretched out
                p.hip = 0.7F - 0.35F * grabbed;
                p.rlx = -1.3F * grabbed; p.rkn = 1.6F * grabbed; p.llx = 0.1F; p.lkn = 1.5F * grabbed;
                p.raz = 1.5F * grabbed; p.rax = -0.2F;
                p.lax = -0.8F * grabbed; p.lel = -0.8F;
                p.head = 0.4F * grabbed; p.headTurn = -0.7F * grabbed;
                p.roll = -12 * freed + shake * 2 * grabbed * (1 - freed);
            }
            case WITHERED_SIDE -> {
                p.spine = 0.15F * grabbed;
                p.hip = 0.7F - 0.45F * freed;
                p.laz = -1.6F * grabbed; p.lax = -0.2F;
                p.rax = -1.8F * grabbed; p.rel = -1.2F * grabbed;
                p.head = -0.3F * grabbed;
                p.roll = 30 * freed; p.llz = -0.35F * grabbed;
            }
            case VENOM_LEG -> { // knocked onto the back and dragged by the leg
                float down = ease(3, 14, t);
                p.pitch = -88 * down;
                p.hip = 0.7F - 0.55F * down;
                p.llx = -0.9F * grabbed; p.lkn = 0.3F;
                p.rlx = -0.6F - fight * 0.8F; p.rkn = 1.0F + fight * 0.5F;
                p.rax = -2.4F + fight * 0.7F; p.lax = -2.4F - fight * 0.7F;
                p.rel = -0.6F; p.lel = -0.6F;
                p.head = 0.5F + shake * 0.1F;
            }
            case SHOT_LEG -> {
                float hit = ease(kind.pop - 2, kind.pop + 2, t);
                p.spine = -0.3F * hit;
                p.rlx = 0.9F * hit; p.llx = -0.4F * hit; p.lkn = 0.8F * hit;
                p.hip = 0.7F - 0.35F * ease(kind.pop, kind.pop + 8, t);
                p.rax = -1.6F * hit; p.lax = -1.2F * hit; p.raz = 0.8F * hit; p.laz = -0.8F * hit;
                p.head = -0.5F * hit;
            }
            case MELTED, LAVA -> { // sinking as the legs give way
                p.hip = 0.7F - 0.45F * ease(8, kind.pop, t);
                p.rlz = 0.3F * grabbed; p.llz = -0.3F * grabbed;
                p.rkn = 0.9F * ease(6, 30, t); p.lkn = p.rkn * 0.7F;
                p.rax = -2.5F + fight * 0.5F; p.lax = -2.5F - fight * 0.5F;
                p.raz = 0.5F; p.laz = -0.5F;
                p.head = -0.4F + shake * 0.12F;
            }
            case BLOWN_APART -> {
                float k = ease(0, 6, t);
                p.hip = 0.7F + 0.6F * Mth.sin(k * Mth.PI) - 0.5F * k;
                p.pitch = -90 * k;
            }
            case BROKEN_LEGS -> {
                float k = ease(0, 6, t);
                p.hip = 0.7F - 0.45F * k;
                p.rks = 1.4F * k; p.lkn = 2.0F * k; p.rlx = -0.8F * k; p.llz = -0.7F * k;
                p.spine = 0.6F * k;
                p.rax = -1.3F * k; p.lax = -1.3F * k; p.head = -0.4F * k;
            }
            case FLATTENED -> {
                float k = ease(16, 20, t);
                p.pitch = -90 * k;
                p.hip = 0.7F - 0.57F * k;
                p.rax = -0.5F - 2.0F * grabbed * (1 - k); p.lax = p.rax;
                p.raz = 1.4F * k; p.laz = -1.4F * k; p.rlz = 0.5F * k; p.llz = -0.5F * k;
            }
            case BURNED -> { // flailing, then stop-drop-and-roll
                float drop = ease(14, 24, t);
                p.rax = -2.6F + Mth.sin(t * 1.7F) * 1.0F; p.lax = -2.6F - Mth.sin(t * 1.7F) * 1.0F;
                p.raz = 0.6F; p.laz = -0.6F;
                p.rlx = fight * 0.8F; p.llx = -fight * 0.8F; p.rkn = 0.6F; p.lkn = 0.6F;
                p.pitch = -85 * drop;
                p.roll = drop * Mth.sin(t * 0.55F) * 75;
                p.hip = 0.7F - 0.52F * drop;
            }
            case DROWNED, SUFFOCATED -> { // clutching the throat
                p.rax = -1.6F; p.lax = -1.6F; p.raz = -0.55F; p.laz = 0.55F; p.rel = -1.7F; p.lel = -1.7F;
                p.head = -0.5F + shake * 0.1F;
                float down = ease(16, kind.scene, t);
                p.hip = 0.7F - 0.4F * down; p.pitch = 40 * down;
                p.rkn = 1.5F * down; p.lkn = 1.5F * down; p.rlx = -0.6F * down; p.llx = -0.6F * down;
            }
            case FROZEN -> { // shivering to a halt
                float stiff = 1 - ease(10, 36, t);
                p.rax = -0.9F + shake * 0.12F * stiff; p.lax = -0.9F - shake * 0.12F * stiff;
                p.raz = -0.45F; p.laz = 0.45F; p.rel = -1.6F; p.lel = -1.6F;
                p.head = 0.45F; p.spine = 0.3F;
                p.roll = shake * 3 * stiff; p.rkn = 0.25F; p.lkn = 0.25F; p.hip = 0.66F;
            }
            case SHOCKED -> {
                float s2 = Mth.sin(t * 3.7F);
                p.rax = -1.6F + shake; p.lax = -1.6F - s2; p.raz = 1.0F + s2 * 0.4F; p.laz = -1.0F + shake * 0.4F;
                p.rlx = s2 * 0.6F; p.llx = -shake * 0.6F; p.rkn = Math.abs(shake); p.lkn = Math.abs(s2);
                p.head = -0.6F + s2 * 0.3F; p.spine = -0.3F;
                float down = ease(kind.scene - 12, kind.scene, t);
                p.pitch = -88 * down; p.hip = 0.7F - 0.55F * down;
            }
            case STARVED, KNOCKED_OUT, PRICKLED -> {
                float down = ease(4, kind.scene, t);
                p.hip = 0.7F - 0.45F * down;
                p.pitch = 30 * down;
                p.rkn = 1.7F * down; p.lkn = 1.7F * down; p.rlx = -0.8F * down; p.llx = -0.2F * down;
                p.head = 0.5F * down + (kind == Injury.PRICKLED ? shake * 0.2F : 0);
                p.rax = -0.7F; p.lax = -0.7F; p.rel = -1.0F; p.lel = -1.0F;
            }
            default -> { }
        }
        return p;
    }

    private static Rig.Pose after(Injury kind, float t, float walk, float moving, float growth) {
        Rig.Pose p = new Rig.Pose();
        float breath = Mth.sin(t * 0.12F);
        if (kind == Injury.FLATTENED) {
            return scene(kind, kind.scene);
        }
        if (kind == Injury.DROWNED || kind == Injury.SUFFOCATED || kind == Injury.KNOCKED_OUT
                || kind == Injury.SHOCKED) { // flat on the back, coughing or twitching
            float cough = Math.max(0, Mth.sin(t * 0.35F)) * Math.max(0, Mth.sin(t * 0.07F)) * (1 - growth);
            p.pitch = -90 + 35 * cough;
            p.hip = 0.14F + 0.1F * cough;
            p.raz = 0.7F; p.laz = -0.5F; p.rax = -0.3F - cough; p.lax = -0.2F; p.rlz = 0.15F; p.llz = -0.2F;
            p.lkn = 0.4F; p.llx = -0.4F;
            p.head = 0.3F * cough + breath * 0.05F; p.headTurn = 0.6F * (1 - cough);
            if (kind == Injury.SHOCKED && t % 37 < 5) { p.rax -= 1.0F; p.rkn = 1.0F; }
            return p;
        }
        if (kind.crawls) { // army crawl: opposite arm and leg, hips rocking
            float c = walk * 3.2F;
            float s = Mth.sin(c) * moving;
            float k = Mth.cos(c) * moving;
            p.pitch = 82 - 6 * Math.abs(k);
            p.hip = 0.19F + 0.05F * Math.abs(k) + breath * 0.008F;
            p.roll = s * 11;
            p.spine = -0.22F - 0.08F * Math.abs(s);
            p.head = -1.05F + 0.12F * s + breath * 0.04F;
            p.headTurn = s * 0.15F;
            p.rax = -2.55F - 0.55F * s; p.lax = -2.55F + 0.55F * s;
            p.raz = 0.28F + 0.25F * Math.max(0, -k); p.laz = -0.28F - 0.25F * Math.max(0, k);
            p.rel = -0.7F - 0.7F * Math.max(0, k); p.lel = -0.7F - 0.7F * Math.max(0, -k);
            p.rlz = 0.22F; p.llz = -0.22F;
            p.rlx = 0.05F - 0.3F * Math.max(0, -s); p.llx = 0.05F - 0.3F * Math.max(0, s);
            p.rkn = 0.25F + 0.9F * Math.max(0, -s); p.lkn = 0.25F + 0.9F * Math.max(0, s);
            if (kind == Injury.BROKEN_LEGS) { // useless legs drag behind, bent wrong until they heal
                float broken = 1 - growth;
                p.rkn = 0.2F; p.lkn = 0.2F + 1.2F * broken;
                p.rks = 1.3F * broken; p.lks = -0.5F * broken; p.rlz += 0.25F * broken;
                p.rlx = 0; p.llx = 0;
            }
            if (kind == Injury.BLOWN_APART) { // only a torso: roll about helplessly
                p.roll = Mth.sin(t * 0.18F + walk * 3) * 28 * (1 - growth);
            }
            if (moving < 0.1F) { // propped on the elbows, panting
                p.rax = -2.1F; p.lax = -2.1F; p.rel = -1.35F; p.lel = -1.35F;
                p.spine = -0.4F - breath * 0.05F;
            }
            return p;
        }
        // standing injuries
        float step = Mth.sin(walk * 2.4F) * moving;
        p.rlx = step * 0.7F; p.llx = -step * 0.7F;
        p.rax = -step * 0.5F; p.lax = step * 0.5F;
        p.raz = 0.07F; p.laz = -0.07F;
        p.head = 0.05F + breath * 0.03F;
        if (kind.lost(Parts.LEGS)) { // hopping on the one good leg
            float hop = Math.abs(Mth.sin(walk * 3.4F)) * moving;
            p.hip = 0.68F + 0.22F * hop;
            p.spine = 0.18F;
            p.roll = kind.lost(Parts.RIGHT_LEG) ? -7 : 7;
            p.rax = -0.3F - 0.6F * hop; p.lax = -0.3F - 0.6F * hop; p.raz = 0.8F; p.laz = -0.8F;
            p.rkn = 0.5F * hop; p.lkn = 0.5F * hop; p.rlx = -0.2F * hop; p.llx = -0.2F * hop;
        } else if (kind.lost(Parts.ARMS)) {
            boolean right = kind.lost(Parts.RIGHT_ARM);
            boolean left = kind.lost(Parts.LEFT_ARM);
            p.spine = 0.2F;
            p.head = 0.3F + breath * 0.05F;
            if (right && !left) { // the good hand clutches the stump
                p.lax = -0.85F; p.laz = 0.75F; p.lel = -0.9F; p.headTurn = 0.45F;
            } else if (left && !right) {
                p.rax = -0.85F; p.raz = -0.75F; p.rel = -0.9F; p.headTurn = -0.45F;
            } else {
                p.roll = Mth.sin(t * 0.09F) * 5;
            }
        } else if (kind == Injury.HEADLESS) { // feeling around for it
            p.rax = -1.4F + Mth.sin(t * 0.13F) * 0.35F; p.lax = -1.4F - Mth.sin(t * 0.17F) * 0.35F;
            p.raz = Mth.sin(t * 0.11F) * 0.4F; p.laz = -p.raz;
            p.roll = Mth.sin(t * 0.08F) * 8;
        } else if (kind == Injury.FROZEN) {
            float thaw = Mth.clamp(growth, 0, 1);
            Rig.Pose stiff = scene(kind, kind.scene);
            return Rig.Pose.mix(stiff, p, ease(0.6F, 1, thaw));
        } else { // hunched over
            p.spine = 0.3F * (1 - growth);
            p.lax = -0.8F; p.laz = 0.4F; p.lel = -1.2F;
        }
        return p;
    }
}
