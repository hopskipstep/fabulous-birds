package com.example.fabulousbirds.client.seagull;

import com.example.fabulousbirds.FabulousBirds;
import com.example.fabulousbirds.client.BirdPose;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelLayerLocation;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The seagull, converted from the user's Blockbench model ({@code seagull.bbmodel}, box UV, 32×32):
 * same boxes and UV offsets; Blockbench (x, y, z) maps to model space (−x, 24 − y, z), which is a half turn about the z
 * axis, so x and y rotations change sign and z rotations don't.
 * <ul>
 *   <li>a 4×4×4 body with a tall 4×7×3 head/neck block in front of it,</li>
 *   <li>a split beak (upper and lower half, 2×1×4 each): the lower half drops to open it,</li>
 *   <li>1×3×5 wings folded along the body, each with a 1×3 plane across its inside,</li>
 *   <li>a flat 4×4 tail plane, tilted 8° down,</li>
 *   <li>1×3×1 legs.</li>
 * </ul>
 * The parts are regrouped so they can move: everything but the legs hangs on a torso hinged at the top of the legs
 * (pecking tips it forward), the head turns on the neck, the beak sits in a group at its base (the lower half opens
 * only while calling) and each wing slab hangs on a shoulder group. The flight pose isn't in the Blockbench
 * file: the wing slabs are turned (as quaternions, blended by the in-air weight) so the 5-long side points out, the
 * 3-wide side back and the 1-thick side up.
 */
public class SeagullModel extends EntityModel<SeagullRenderState> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(FabulousBirds.id("seagull"), "main");
	private static final float DEG = (float) (Math.PI / 180);

	// Wing slab orientations. Ground: the Blockbench rotation (x -2°, y ∓1° there; signs flipped for model space).
	private static final Quaternionf LEFT_GROUND = new Quaternionf().rotationZYX(0, 1 * DEG, 2 * DEG);
	private static final Quaternionf RIGHT_GROUND = new Quaternionf().rotationZYX(0, -1 * DEG, 2 * DEG);
	// Flight: left slab z (length) -> +x (out), y (width) -> +z (back), x (thickness) -> +y; the right one mirrored.
	private static final Quaternionf LEFT_FLIGHT = fromColumns(new Vector3f(0, 1, 0), new Vector3f(0, 0, 1), new Vector3f(1, 0, 0));
	private static final Quaternionf RIGHT_FLIGHT = fromColumns(new Vector3f(0, -1, 0), new Vector3f(0, 0, 1), new Vector3f(-1, 0, 0));

	private final Quaternionf blend = new Quaternionf();
	private final Vector3f euler = new Vector3f();

	private final ModelPart torso;
	private final ModelPart head;
	private final ModelPart beak;
	private final ModelPart lowerBeak;
	private final ModelPart tail;
	private final ModelPart leftWing;
	private final ModelPart rightWing;
	private final ModelPart leftFeathers;
	private final ModelPart rightFeathers;
	private final ModelPart leftLeg;
	private final ModelPart rightLeg;

	public SeagullModel(final ModelPart root) {
		super(root);
		this.torso = root.getChild("torso");
		this.head = this.torso.getChild("head");
		this.beak = this.head.getChild("beak");
		this.lowerBeak = this.beak.getChild("lower");
		this.tail = this.torso.getChild("tail");
		this.leftWing = this.torso.getChild("left_wing");
		this.rightWing = this.torso.getChild("right_wing");
		this.leftFeathers = this.leftWing.getChild("feathers");
		this.rightFeathers = this.rightWing.getChild("feathers");
		this.leftLeg = root.getChild("left_leg");
		this.rightLeg = root.getChild("right_leg");
	}

	private static Quaternionf fromColumns(final Vector3f x, final Vector3f y, final Vector3f z) {
		return new Quaternionf().setFromNormalized(new Matrix3f(x, y, z));
	}

	/** The model in the parent's frame: boxes are given in model space and moved by the group's pivot. */
	public static LayerDefinition createBodyLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		// Torso: hinged at the top of the legs (model y 21, z 0.5). Child pivots below are relative to it.
		float tx = 0.0F;
		float ty = 21.0F;
		float tz = 0.5F;
		PartDefinition torso = root.addOrReplaceChild("torso", CubeListBuilder.create(), PartPose.offset(tx, ty, tz));

		// Body: Blockbench [-2,2,0]..[2,6,4] -> model x -2..2, y 18..22, z 0..4.
		torso.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, 18.0F - ty, 0.0F - tz, 4, 4, 4), PartPose.ZERO);

		// Head/neck: Blockbench [-2,2,-3]..[2,9,0], pivot at the bottom of the neck (Blockbench origin [0,2,0] -> 0,22,0).
		PartDefinition head = torso.addOrReplaceChild("head", CubeListBuilder.create().texOffs(0, 8).addBox(-2.0F, -7.0F, -3.0F, 4, 7, 3),
			PartPose.offset(0.0F - tx, 22.0F - ty, 0.0F - tz));
		// Beak: hinged where both halves meet the head (Blockbench origin [0,7,-3] -> 0,17,-3; relative to the neck: 0,-5,-3).
		PartDefinition beak = head.addOrReplaceChild("beak", CubeListBuilder.create().texOffs(16, 13).addBox(-1.0F, -1.0F, -4.0F, 2, 1, 4),
			PartPose.offset(0.0F, -5.0F, -3.0F));
		beak.addOrReplaceChild("lower", CubeListBuilder.create().texOffs(16, 8).addBox(-1.0F, 0.0F, -4.0F, 2, 1, 4), PartPose.ZERO);

		// Tail plane: Blockbench [-2,6.01,3.86]..[2,6.01,7.86] about [-0.5,6,4], tilted -8° there (+8° here).
		torso.addOrReplaceChild("tail", CubeListBuilder.create().texOffs(11, 20).addBox(-2.5F, -0.00973F, -0.13917F, 4, 0, 4),
			PartPose.offsetAndRotation(0.5F - tx, 18.0F - ty, 4.0F - tz, 8 * DEG, 0.0F, 0.0F));

		// Wings: shoulders at the top front of each side (Blockbench origins [∓2,6,0] -> ±2,18,0); slabs 1×3×5.
		PartDefinition leftWing = torso.addOrReplaceChild("left_wing", CubeListBuilder.create(), PartPose.offset(2.0F - tx, 18.0F - ty, 0.0F - tz));
		PartDefinition leftFeathers = leftWing.addOrReplaceChild("feathers", CubeListBuilder.create().texOffs(16, 0).addBox(0.0F, 0.0F, 0.0F, 1, 3, 5),
			PartPose.ZERO);
		// Inside each wing a plane across it, 1 wide and 3 tall, at 3 from the shoulder: Blockbench 0×3×1 planes turned
		// 90° about Y (here -90°: the x axis is mirrored). They hang on the slab ("feathers"), which is what the folded and
		// spread poses turn, so they go wherever it goes. Left: Blockbench [-2.5,3,2.5]..[-2.5,6,3.5] about [-2.5,4.5,3]
		// -> pivot 2.5,19.5,3 (0.5,1.5,3 from the shoulder, where the slab's pivot is too).
		leftFeathers.addOrReplaceChild("inner", CubeListBuilder.create().texOffs(7, 19).addBox(0.0F, -1.5F, -0.5F, 0, 3, 1),
			PartPose.offsetAndRotation(0.5F, 1.5F, 3.0F, 0.0F, -90 * DEG, 0.0F));
		PartDefinition rightWing = torso.addOrReplaceChild("right_wing", CubeListBuilder.create(), PartPose.offset(-2.0F - tx, 18.0F - ty, 0.0F - tz));
		PartDefinition rightFeathers = rightWing.addOrReplaceChild("feathers", CubeListBuilder.create().texOffs(0, 18).addBox(-1.0F, 0.0F, 0.0F, 1, 3, 5),
			PartPose.ZERO);
		// Right: Blockbench [-2.5,3,7.5]..[-2.5,6,8.5] about the same [-2.5,4.5,3] (the turn brings it across to the right
		// wing, x 2..3) -> pivot 2.5,19.5,3 (4.5,1.5,3 from this shoulder).
		rightFeathers.addOrReplaceChild("inner", CubeListBuilder.create().texOffs(23, 1).addBox(0.0F, -1.5F, 4.5F, 0, 3, 1),
			PartPose.offsetAndRotation(4.5F, 1.5F, 3.0F, 0.0F, -90 * DEG, 0.0F));

		// Legs: hinged at the hip, Blockbench x 0.5..1.5 / -1.5..-0.5, y 0..3 -> model y 21..24.
		root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(24, 24).addBox(-0.5F, 0.0F, -0.5F, 1, 3, 1),
			PartPose.offset(-1.0F, 21.0F, 0.5F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(0, 26).addBox(-0.5F, 0.0F, -0.5F, 1, 3, 1),
			PartPose.offset(1.0F, 21.0F, 0.5F));
		return LayerDefinition.create(mesh, 32, 32);
	}

	/** Ticks per peck. Gulls peck slower and harder than songbirds. */
	private static final float PECK_CYCLE = 6.0F;

	/**
	 * Torso pitch (degrees) during a run of pecks: a jab down to 36–44° (at ~44° the beak tip reaches the ground; the
	 * head doesn't bend, so the whole body tips that far), back up to ~10°; one peck in six is skipped.
	 */
	private static float peckPitch(final float ageInTicks, final int seed) {
		float t = ageInTicks / PECK_CYCLE + (seed & 15) * 0.37F;
		int n = Mth.floor(t);
		float u = t - n;
		int h = (n * 0x45D9F3B) ^ (seed * 0x27D4EB2D);
		h ^= h >>> 15;
		boolean hold = h % 6 == 0;
		float depth = 0.75F + 0.25F * ((h >>> 3) & 3) / 3.0F;
		float strike;
		if (hold) {
			strike = 0.0F;
		} else if (u < 0.3F) {
			float k = u / 0.3F;
			strike = k * k * (3 - 2 * k);
		} else {
			float k = (u - 0.3F) / 0.7F;
			strike = 1.0F - k * k * (3 - 2 * k);
		}
		return 10.0F + 34.0F * depth * strike;
	}

	/** Wing slab between folded ({@code spread} 0) and spread ({@code spread} 1). */
	private void spread(final ModelPart feathers, final Quaternionf ground, final Quaternionf flight, final float spread) {
		this.blend.set(ground).slerp(flight, spread);
		this.blend.getEulerAnglesZYX(this.euler);
		feathers.xRot = this.euler.x;
		feathers.yRot = this.euler.y;
		feathers.zRot = this.euler.z;
	}

	/** Raise (positive) or lower both wings, and sweep them back (positive) or forward, radians. */
	private void wings(final float raise, final float sweep) {
		this.leftWing.zRot = -raise;
		this.rightWing.zRot = raise;
		this.leftWing.yRot = -sweep;
		this.rightWing.yRot = sweep;
	}

	/** Moves {@code poseStack} to the base of the beak, in the beak's frame (for the held item). */
	public void translateToBeak(final com.mojang.blaze3d.vertex.PoseStack poseStack) {
		this.root().translateAndRotate(poseStack);
		this.torso.translateAndRotate(poseStack);
		this.head.translateAndRotate(poseStack);
		this.beak.translateAndRotate(poseStack);
	}

	@Override
	public void setupAnim(final SeagullRenderState state) {
		super.setupAnim(state);
		float air = Mth.clamp(state.air, 0.0F, 1.0F);
		BirdPose pose = state.pose;
		boolean posed = state.flying && pose.active;
		float dive = posed ? pose.dive : 0;
		// A diving gull tucks its wings in again.
		float spread = air * (1.0F - 0.8F * Math.min(1.0F, dive * 1.4F));
		this.spread(this.leftFeathers, LEFT_GROUND, LEFT_FLIGHT, spread);
		this.spread(this.rightFeathers, RIGHT_GROUND, RIGHT_FLIGHT, spread);

		// The beak is closed (also around anything held in it) and opens only to call.
		this.lowerBeak.xRot = state.gape * 0.42F;

		// Head: always upright (never nods forward); on the ground it only turns to look around, in flight it is still.
		this.head.yRot = Mth.clamp(state.yRot, -70, 70) * DEG * (1 - air);
		this.head.xRot = 0.0F;

		boolean afloat = state.swimming && !state.flying;
		boolean resting = state.resting && !state.flying && !state.swimming; // never in the air or on the water
		this.leftLeg.visible = !afloat && !resting;
		this.rightLeg.visible = !afloat && !resting;
		if (resting) {
			this.torso.y += 2.0F; // sunk down onto the legs, belly on the ground
			return;
		}

		if (!state.flying) {
			// Walking: quick alternating steps (short legs: about half a block per step), a slight sway; the tail bobs.
			float step = Mth.cos(state.walkAnimationPos * 1.8F) * state.walkAnimationSpeed;
			this.leftLeg.xRot = step * 1.1F;
			this.rightLeg.xRot = -step * 1.1F;
			this.torso.zRot = step * 0.06F;
			this.tail.xRot += Mth.sin(state.ageInTicks * 0.15F) * 0.05F;
			if (afloat) {
				this.torso.zRot = Mth.sin(state.ageInTicks * 0.08F) * 0.04F; // rocking on the swell
			}
			if (state.peck > 0.001F) {
				// The whole bird (body, head, wings, tail) tips forward over its feet; the legs stay as they are.
				float tip = Mth.lerp(state.peck, 0.0F, peckPitch(state.ageInTicks, state.peckSeed));
				this.torso.xRot = tip * DEG;
			}
			if (state.patter > 0.01F) {
				// Running over the water on take-off.
				float run = Mth.sin(state.ageInTicks * 1.6F) * state.patter;
				this.leftLeg.xRot = run * 1.2F;
				this.rightLeg.xRot = -run * 1.2F;
			}
			return;
		}

		if (!pose.active) {
			// No flight pose (visuals off, server without the mod): spread wings, plain wingbeats.
			this.spread(this.leftFeathers, LEFT_GROUND, LEFT_FLIGHT, 1.0F);
			this.spread(this.rightFeathers, RIGHT_GROUND, RIGHT_FLIGHT, 1.0F);
			this.wings(Mth.sin(state.flap) * 0.6F, 0.0F);
			this.leftLeg.xRot = 1.2F;
			this.rightLeg.xRot = 1.2F;
			return;
		}

		float a = pose.air;
		float sum = pose.glide + pose.flap + pose.flare + pose.hover + pose.dive;
		float norm = sum > 1.0E-3F ? 1.0F / Math.max(sum, 1.0F) : 0;
		float g = pose.glide * norm;
		float f = pose.flap * norm;
		float fl = pose.flare * norm;
		float h = pose.hover * norm;
		float d = pose.dive * norm;
		// Gulls beat their long wings slower than small birds.
		float beat = Mth.sin(pose.beat * 0.7F);
		float stroke = Mth.cos(pose.beat * 0.7F);

		// Wings: a slight dihedral in a glide, deep slow beats when flapping, raised and forward in the flare.
		float raise = g * 0.1F + f * 0.7F * pose.power * beat + h * 0.9F * beat - d * 0.1F + fl * (0.4F + 0.2F * beat);
		float sweep = g * 0.05F + f * 0.15F * stroke + h * 0.3F * stroke + d * 0.6F - fl * 0.45F;
		this.wings(a * raise, a * sweep);

		// Legs angled back in flight with the feet still showing below the body (further back in a dive),
		// forward and down in the flare and on the water run.
		float leg = (g + f) * 0.6F + d * 1.0F + h * 0.3F - fl * 0.8F;
		if (state.patter > 0.01F) {
			leg = Mth.sin(state.ageInTicks * 1.6F) * 0.9F * state.patter;
		}
		this.leftLeg.xRot = a * leg;
		this.rightLeg.xRot = a * (state.patter > 0.01F ? -leg : leg);

		// Tail fans down to brake.
		this.tail.xRot += -a * (h + fl) * 0.5F;
	}
}
