package com.example.fabulousbirds.world;

import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.objects.ObjectIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;

/** Which perch blocks are taken, so parrots spread out instead of stacking on the same post. */
public final class PerchRegistry {
	private record Claim(int entityId, long until) {
	}

	private final Long2ObjectOpenHashMap<Claim> claims = new Long2ObjectOpenHashMap<>();

	public void claim(final BlockPos pos, final Entity bird, final long now, final int ticks) {
		this.release(bird);
		this.claims.put(pos.asLong(), new Claim(bird.getId(), now + ticks));
	}

	public void release(final Entity bird) {
		int id = bird.getId();
		this.claims.values().removeIf(c -> c.entityId == id);
	}

	public boolean claimedByOther(final BlockPos pos, final Entity bird, final long now) {
		Claim c = this.claims.get(pos.asLong());
		return c != null && c.entityId != bird.getId() && c.until > now;
	}

	/** Claims by other birds within {@code radius} blocks (Chebyshev) of {@code pos}. */
	public int crowdNear(final BlockPos pos, final int radius, final Entity bird, final long now) {
		int n = 0;
		int id = bird.getId();
		for (var e : this.claims.long2ObjectEntrySet()) {
			Claim c = e.getValue();
			if (c.entityId == id || c.until <= now) {
				continue;
			}
			long key = e.getLongKey();
			if (Math.abs(BlockPos.getX(key) - pos.getX()) <= radius && Math.abs(BlockPos.getY(key) - pos.getY()) <= radius
				&& Math.abs(BlockPos.getZ(key) - pos.getZ()) <= radius) {
				n++;
			}
		}
		return n;
	}

	public void prune(final long now) {
		ObjectIterator<Claim> it = this.claims.values().iterator();
		while (it.hasNext()) {
			if (it.next().until <= now) {
				it.remove();
			}
		}
	}

	public int size() {
		return this.claims.size();
	}
}
