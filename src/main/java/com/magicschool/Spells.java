package com.magicschool;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.*;

public class Spells {
    private static final String[] NAMES = {"Люцерна", "Умбра", "Люцерна Гранде", "Аэрис"};

    private static class State {
        int spell;
        boolean lit;
        ServerLevel level;
        BlockPos handLight;
        final List<BlockPos> bigLights = new ArrayList<>();
        int bigTicks;
        Entity held;
        boolean heldHadNoGravity;
        double distance;
        int holdTicks;
    }

    private static final Map<UUID, State> STATES = new HashMap<>();

    private static State state(ServerPlayer p) {
        return STATES.computeIfAbsent(p.getUUID(), id -> new State());
    }

    public static boolean isLit(ServerPlayer p) {
        return state(p).lit;
    }

    public static void nextSpell(ServerPlayer p) {
        State s = state(p);
        s.spell = (s.spell + 1) % NAMES.length;
        p.displayClientMessage(Component.literal("Заклинание: " + NAMES[s.spell]), true);
    }

    public static void cast(ServerPlayer p) {
        State s = state(p);
        s.level = p.serverLevel();
        switch (s.spell) {
            case 0 -> { s.lit = true; sound(p, 1.6f); }
            case 1 -> { stopAll(p); sound(p, 0.6f); }
            case 2 -> { bigLight(p, s); sound(p, 2.0f); }
            case 3 -> levitate(p, s);
        }
    }

    private static void sound(ServerPlayer p, float pitch) {
        p.serverLevel().playSound(null, p.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.PLAYERS, 1.5f, pitch);
    }

    // свет ставим только в пустой воздух, чтобы ничего не сломать
    private static boolean placeLight(ServerLevel level, BlockPos pos) {
        if (!level.isLoaded(pos) || !level.getBlockState(pos).isAir()) return false;
        level.setBlock(pos, Blocks.LIGHT.defaultBlockState(), 3);
        return true;
    }

    private static void removeLight(ServerLevel level, BlockPos pos) {
        if (level.getBlockState(pos).is(Blocks.LIGHT)) level.removeBlock(pos, false);
    }

    private static void bigLight(ServerPlayer p, State s) {
        clearBig(s);
        BlockPos center = p.blockPosition().above(2);
        for (int x = -32; x <= 32; x += 8)
            for (int z = -32; z <= 32; z += 8)
                for (int y = -8; y <= 8; y += 8) {
                    BlockPos pos = center.offset(x, y, z);
                    if (placeLight(s.level, pos)) s.bigLights.add(pos);
                }
        s.bigTicks = 20 * 30;
        s.level.sendParticles(ParticleTypes.END_ROD, p.getX(), p.getEyeY() + 1, p.getZ(), 200, 0.5, 0.5, 0.5, 0.4);
    }

    private static void clearBig(State s) {
        for (BlockPos pos : s.bigLights) removeLight(s.level, pos);
        s.bigLights.clear();
    }

    private static void levitate(ServerPlayer p, State s) {
        if (s.held != null) {
            release(s);
            return;
        }
        Vec3 eye = p.getEyePosition();
        Vec3 end = eye.add(p.getLookAngle().scale(16));
        HitResult wall = s.level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (wall.getType() != HitResult.Type.MISS) end = wall.getLocation();
        EntityHitResult hit = ProjectileUtil.getEntityHitResult(s.level, p, eye, end,
                new AABB(eye, end).inflate(1),
                e -> e != p && !e.isSpectator() && (e instanceof LivingEntity || e instanceof ItemEntity));
        if (hit == null) {
            p.displayClientMessage(Component.literal("Наведись на моба или предмет"), true);
            return;
        }
        s.held = hit.getEntity();
        s.heldHadNoGravity = s.held.isNoGravity();
        s.held.setNoGravity(true);
        s.distance = Math.max(3, p.distanceTo(s.held));
        s.holdTicks = 20 * 10;
        sound(p, 1.2f);
    }

    private static void release(State s) {
        if (s.held == null) return;
        s.held.setNoGravity(s.heldHadNoGravity);
        s.held = null;
    }

    public static void tick(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s == null || s.level == null) return;

        if (s.lit) {
            BlockPos head = BlockPos.containing(p.getEyePosition());
            if (!head.equals(s.handLight)) {
                if (s.handLight != null) removeLight(s.level, s.handLight);
                s.handLight = placeLight(s.level, head) ? head : null;
            }
            boolean main = p.getMainHandItem().is(MagicSchool.WAND.get());
            if ((main || p.getOffhandItem().is(MagicSchool.WAND.get())) && p.tickCount % 3 == 0) {
                Vec3 look = p.getLookAngle();
                Vec3 side = Vec3.directionFromRotation(0, p.getYRot() + 90).scale(main ? 0.35 : -0.35);
                Vec3 tip = p.getEyePosition().add(look.scale(0.9)).add(side).add(0, -0.2, 0);
                s.level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, tip.x, tip.y, tip.z, 1, 0, 0, 0, 0);
            }
        }

        if (s.bigTicks > 0 && --s.bigTicks == 0) clearBig(s);

        if (s.held != null) {
            if (!s.held.isAlive() || s.held.level() != p.level() || --s.holdTicks <= 0) {
                release(s);
                return;
            }
            Vec3 target = p.getEyePosition().add(p.getLookAngle().scale(s.distance));
            Vec3 move = target.subtract(s.held.position()).scale(0.3);
            s.held.setDeltaMovement(move);
            s.held.hurtMarked = true;
            s.held.fallDistance = 0;
            s.level.sendParticles(ParticleTypes.ENCHANT, s.held.getX(), s.held.getY() + 0.5, s.held.getZ(),
                    3, 0.3, 0.3, 0.3, 0);
        }
    }

    public static void stopAll(ServerPlayer p) {
        State s = STATES.get(p.getUUID());
        if (s != null) stop(s);
    }

    private static void stop(State s) {
        if (s.level == null) return;
        s.lit = false;
        if (s.handLight != null) removeLight(s.level, s.handLight);
        s.handLight = null;
        s.bigTicks = 0;
        clearBig(s);
        release(s);
    }

    public static void stopEverything() {
        STATES.values().forEach(Spells::stop);
        STATES.clear();
    }
}
