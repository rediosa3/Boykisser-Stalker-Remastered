package com.thestalker.events;

import com.thestalker.StalkerConfig;
import com.thestalker.entity.StalkerEntity;
import com.thestalker.init.ModEntities;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Rolls for a new stalker per player once per interval and spawns it far away, partly hidden. */
public class StalkerEvents {
    private long serverStartTick = -1L;
    private final Map<UUID, PlayerRoll> rolls = new HashMap<>();
    private final Set<UUID> sleepers = new HashSet<>();

    private static class PlayerRoll {
        long lastRollTick;
        UUID stalkUUID;

        PlayerRoll(long lastRollTick) {
            this.lastRollTick = lastRollTick;
        }
    }

    @SubscribeEvent
    public void onPlayerTick(TickEvent.PlayerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.player instanceof ServerPlayer sp)) {
            return;
        }
        if (!sp.isSleeping()) {
            this.sleepers.remove(sp.getUUID());
            return;
        }
        if (!this.sleepers.add(sp.getUUID())) {
            return;
        }
        double chance = StalkerConfig.SLEEP_CAT_CHANCE_PERCENT.get() / 100.0;
        if (sp.getRandom().nextDouble() >= chance) {
            return;
        }
        StalkerEntity cat = this.spawnStalkerAt(sp.serverLevel(), sp.getX(), sp.getY(), sp.getZ());
        if (cat != null) {
            cat.startSleep(sp);
        }
    }

    @SubscribeEvent
    public void onServerStarted(ServerStartedEvent event) {
        this.serverStartTick = event.getServer().overworld().getGameTime();
        this.rolls.clear();
    }

    @SubscribeEvent
    public void onServerStopping(ServerStoppingEvent event) {
        this.serverStartTick = -1L;
        this.rolls.clear();
    }

    @SubscribeEvent
    public void onPlayerLoggedOut(PlayerEvent.PlayerLoggedOutEvent event) {
        this.rolls.remove(event.getEntity().getUUID());
        this.sleepers.remove(event.getEntity().getUUID());
    }

    @SubscribeEvent
    public void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase != TickEvent.Phase.END || this.serverStartTick < 0L) {
            return;
        }
        MinecraftServer server = event.getServer();
        long now = server.overworld().getGameTime();
        long intervalTicks = StalkerConfig.ROLL_INTERVAL_SECONDS.get() * 20L;
        double chance = StalkerConfig.STALK_CHANCE_PERCENT.get() / 100.0;

        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (player.isSpectator() || !player.isAlive()) {
                continue;
            }
            PlayerRoll state = this.rolls.computeIfAbsent(player.getUUID(), id -> new PlayerRoll(now));
            if (state.stalkUUID != null) {
                if (StalkerEntity.ALIVE_UUIDS.contains(state.stalkUUID)) {
                    continue;
                }
                state.stalkUUID = null;
            }
            if (now - state.lastRollTick < intervalTicks) {
                continue;
            }
            state.lastRollTick = now;

            ServerLevel level = player.serverLevel();
            if (!this.conditionsMet(level)) {
                continue;
            }
            if (level.random.nextDouble() >= chance) {
                continue;
            }
            StalkerEntity stalker = this.spawnPeekingStalk(player, level, true);
            if (stalker != null) {
                state.stalkUUID = stalker.getUUID();
            }
        }
    }

    private boolean conditionsMet(ServerLevel level) {
        List<? extends String> dimensions = StalkerConfig.ALLOWED_DIMENSIONS.get();
        if (!dimensions.isEmpty() && !dimensions.contains(level.dimension().location().toString())) {
            return false;
        }
        return !StalkerConfig.NIGHT_ONLY.get() || level.dimensionType().hasFixedTime() || !level.isDay();
    }

    /**
     * Picks a spot 25-50 blocks away where the stalker's feet are hidden by blocks but its
     * head (about 3.5 blocks up) is still visible, so it peeks over or around things.
     * Returns null if no good spot was found this time.
     */
    @Nullable
    public StalkerEntity spawnPeekingStalk(ServerPlayer player, ServerLevel level) {
        return this.spawnPeekingStalk(player, level, false);
    }

    @Nullable
    public StalkerEntity spawnPeekingStalk(ServerPlayer player, ServerLevel level, boolean enforceLight) {
        Vec3 eye = player.getEyePosition();
        for (int attempt = 0; attempt < 24; attempt++) {
            double angle = level.random.nextDouble() * Math.PI * 2.0;
            double dist = 25.0 + level.random.nextDouble() * 25.0;
            double x = player.getX() + Math.cos(angle) * dist;
            double z = player.getZ() + Math.sin(angle) * dist;

            level.getChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
            BlockPos ground = this.findGround(level, x, player.getY(), z);
            if (ground == null) {
                continue;
            }
            if (enforceLight && level.getMaxLocalRawBrightness(ground) > StalkerConfig.MAX_LIGHT_LEVEL.get()) {
                continue;
            }

            Vec3 feet = new Vec3(ground.getX() + 0.5, ground.getY() + 0.5, ground.getZ() + 0.5);
            Vec3 head = new Vec3(ground.getX() + 0.5, ground.getY() + 3.5, ground.getZ() + 0.5);
            if (!this.isBlocked(level, eye, feet, player)) {
                continue; // feet must be hidden
            }
            if (this.isBlocked(level, eye, head, player)) {
                continue; // head must be visible
            }
            return this.spawnStalkerAt(level, ground.getX() + 0.5, ground.getY(), ground.getZ() + 0.5);
        }
        return null;
    }

    /** Spawns a plain stalker at an exact spot (also used by the test commands). */
    @Nullable
    public StalkerEntity spawnStalkerAt(ServerLevel level, double x, double y, double z) {
        StalkerEntity stalker = ModEntities.STALKER.get().create(level);
        if (stalker == null) {
            return null;
        }
        stalker.setupStalk(level.random.nextInt(7) + 1);
        stalker.moveTo(x, y, z, level.random.nextFloat() * 360.0f, 0.0f);
        level.addFreshEntity(stalker);
        return stalker;
    }

    public boolean isBlocked(ServerLevel level, Vec3 from, Vec3 to, ServerPlayer player) {
        BlockHitResult hit = level.clip(new ClipContext(from, to,
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, player));
        return hit.getType() != HitResult.Type.MISS;
    }

    @Nullable
    public BlockPos findGround(ServerLevel level, double x, double startY, double z) {
        BlockPos base = BlockPos.containing(x, startY, z);
        for (int dy = 0; dy <= 16; dy++) {
            BlockPos pos = base.below(dy);
            if (!level.isEmptyBlock(pos.below()) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())) {
                return pos;
            }
        }
        for (int dy = 1; dy <= 16; dy++) {
            BlockPos pos = base.above(dy);
            if (!level.isEmptyBlock(pos.below()) && level.isEmptyBlock(pos) && level.isEmptyBlock(pos.above())) {
                return pos;
            }
        }
        return null;
    }
}
