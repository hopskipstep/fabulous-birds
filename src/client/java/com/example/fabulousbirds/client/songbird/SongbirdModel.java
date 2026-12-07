package com.example.fabulousbirds.client.songbird;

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
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * The songbird, converted from the user's Blockbench model ({@code bird_variant_0.bbmodel}), with the same
 * boxes, positions, rotations and box-UV offsets as its Java export:
 * <ul>
 *   <li>a 4×4×4 body with a beak and a tilted 2×2×2 tuft,</li>
 *   <li>1×2×5 wings held straight out from the middle of each side,</li>
 *   <li>two 1×3×1 legs (L-shaped through the texture's transparency), reaching 1 px up into the body,</li>
 *   <li>a flat 2×3 tail.</li>
 * </ul>
 * The parts are regrouped so wings, legs and tail can move around their hinges. Each wing is a group at the
 * shoulder holding the slab. The slab has two rest orientations:
 * <ul>
 *   <li>spread straight out in flight (the original T-pose model: wing slabs rotated 90° about x and ±90° about z);</li>
 *   <li>folded along the body on the ground (the pose in every {@code bird_variant_<n>.bbmodel}: tilted up 15.5°, angled 14.6° out,
 *       rolled 3.3°, 1 px further out).</li>
 * </ul>
 * The two are blended by the bird's in-air weight (quaternion slerp), so the wings fold on landing and open on
 * take-off. In flight the shoulder group's zRot beats the wing up and down and its yRot sweeps it forward or back.
 */
public class SongbirdModel extends EntityModel<SongbirdRenderState> {
	public static final ModelLayerLocation LAYER = new ModelLayerLocation(FabulousBirds.id("songbird"), "main");
	private static final float HALF_PI = (float) (Math.PI / 2);
	private static final float DEG = (float) (Math.PI / 180);

	// Wing slab orientations (ModelPart ZYX order). Blockbench -> model space: x and y rotations change sign.
	private static final Quaternionf RIGHT_FLIGHT = new Quaternionf().rotationZYX(HALF_PI, 0, -HALF_PI);
	private static final Quaternionf LEFT_FLIGHT = new Quaternionf().rotationZYX(-HALF_PI, 0, -HALF_PI);
	private static final Quaternionf RIGHT_GROUND = new Quaternionf().rotationZYX(-3.31804F * DEG, 14.5634F * DEG, -15.49513F * DEG);
	private static final Quaternionf LEFT_GROUND = new Quaternionf().rotationZYX(3.31804F * DEG, -14.5634F * DEG, -15.49513F * DEG);
	// On the ground the slab sits 1 px further out; that shift, expressed in the shoulder's frame.
	private static final Vector3f RIGHT_GROUND_SHIFT = RIGHT_GROUND.transform(new Vector3f(-1, 0, 0));
	private static final Vector3f LEFT_GROUND_SHIFT = LEFT_GROUND.transform(new Vector3f(1, 0, 0));

	private final Quaternionf blend = new Quaternionf();
	private final Vector3f euler = new Vector3f();

	/** Everything but the legs, hinged at the top of the legs: tips and leans on the ground while the legs stay put. */
	private final ModelPart torso;
	private final ModelPart body;
	private final ModelPart tail;
	private final ModelPart leftWing;
	private final ModelPart rightWing;
	private final ModelPart leftFeathers;
	private final ModelPart rightFeathers;
	private final ModelPart leftLeg;
	private final ModelPart rightLeg;

	public SongbirdModel(final ModelPart root) {
		super(root);
		this.torso = root.getChild("torso");
		this.body = this.torso.getChild("body");
		this.tail = this.torso.getChild("tail");
		this.leftWing = this.torso.getChild("left_wing");
		this.rightWing = this.torso.getChild("right_wing");
		this.leftFeathers = this.leftWing.getChild("feathers");
		this.rightFeathers = this.rightWing.getChild("feathers");
		this.leftLeg = root.getChild("left_leg");
		this.rightLeg = root.getChild("right_leg");
	}

	public static LayerDefinition createBodyLayer() {
		MeshDefinition mesh = new MeshDefinition();
		PartDefinition root = mesh.getRoot();

		// Torso: hinged at the top of the legs (2 px up, over the legs). Children are placed relative to it, so their
		// positions below are the export's minus (0, 22, -0.5).
		PartDefinition torso = root.addOrReplaceChild("torso", CubeListBuilder.create(), PartPose.offset(0.0F, 22.0F, -0.5F));

		// Body (pivot on the ground, as in the export's bb_main), with the tuft and beak.
		PartDefinition body = torso.addOrReplaceChild("body", CubeListBuilder.create().texOffs(0, 0).addBox(-2.0F, -6.0F, -2.0F, 4, 4, 4),
			PartPose.offset(0.0F, 2.0F, 0.5F));
		body.addOrReplaceChild("tuft", CubeListBuilder.create().texOffs(0, 15).addBox(-1.0F, 0.0F, 0.0F, 2, 2, 2),
			PartPose.offsetAndRotation(0.0F, -6.0F, -2.0F, 0.5236F, 0.0F, 0.0F));
		body.addOrReplaceChild("beak", CubeListBuilder.create().texOffs(8, 15).addBox(-0.5F, -4.0F, -3.0F, 1, 1, 2), PartPose.ZERO);

		// Tail: a flat plane hinged at the back of the body, 1 px above its bottom edge (bird_variant_7.bbmodel's
		// fix: Blockbench y -3 instead of -2); the plane is the export's flipped copy (cube_r1).
		PartDefinition tail = torso.addOrReplaceChild("tail", CubeListBuilder.create(), PartPose.offset(0.0F, -1.0F, 2.5F));
		tail.addOrReplaceChild("feathers", CubeListBuilder.create().texOffs(-3, 19).addBox(-1.0F, 2.0F, 2.0F, 2, 0, 3),
			PartPose.offsetAndRotation(0.0F, 2.0F, -2.0F, 0.0F, 0.0F, (float) -Math.PI));

		// Wings: shoulder groups in the middle of each side, holding the exported slabs.
		PartDefinition rightWing = torso.addOrReplaceChild("right_wing", CubeListBuilder.create(), PartPose.offset(-2.0F, -2.0F, 0.5F));
		rightWing.addOrReplaceChild("feathers", CubeListBuilder.create().texOffs(12, 8).addBox(0.0F, -1.0F, 0.0F, 1, 2, 5),
			PartPose.rotation(-HALF_PI, 0.0F, HALF_PI));
		PartDefinition leftWing = torso.addOrReplaceChild("left_wing", CubeListBuilder.create(), PartPose.offset(2.0F, -2.0F, 0.5F));
		leftWing.addOrReplaceChild("feathers", CubeListBuilder.create().texOffs(0, 8).addBox(-0.9F, -1.0F, 0.0F, 1, 2, 5),
			PartPose.rotation(-HALF_PI, 0.0F, -HALF_PI));

		// Legs: hinged at the hip, 2 px up (same boxes as the export, measured from the hip: the top pixel sits inside the body).
		root.addOrReplaceChild("right_leg", CubeListBuilder.create().texOffs(16, 0).addBox(-0.5F, -1.0F, -0.5F, 1, 3, 1),
			PartPose.offset(-1.0F, 22.0F, -0.5F));
		root.addOrReplaceChild("left_leg", CubeListBuilder.create().texOffs(16, 4).addBox(-0.5F, -1.0F, -0.5F, 1, 3, 1),
			PartPose.offset(1.0F, 22.0F, -0.5F));
		return LayerDefinition.create(mesh, 32, 32);
	}

	/** Ticks per peck: about five pecks a second. */
	private static final float PECK_CYCLE = 4.0F;

	/**
	 * Body pitch (degrees) during a run of rapid pecks: a quick jab down to ~52° and a slightly slower lift to ~30°,
	 * never back upright. Each peck varies a little in depth, and now and then the bird holds raised for a beat.
	 */
	private static float peckPitch(final float ageInTicks, final int seed) {
		float t = ageInTicks / PECK_CYCLE + (seed & 15) * 0.37F;
		int n = Mth.floor(t);
		float u = t - n;
		int h = (n * 0x45D9F3B) ^ (seed * 0x27D4EB2D);
		h ^= h >>> 15;
		boolean hold = (h & 7) == 0; // about one peck in eight is skipped: a short look
		float depth = 0.7F + 0.3F * ((h >>> 3) & 3) / 3.0F;
		float strike;
		if (hold) {
			strike = 0.0F;
		} else if (u < 0.3F) {
			float k = u / 0.3F;
			strike = k * k * (3 - 2 * k); // jab down
		} else {
			float k = (u - 0.3F) / 0.7F;
			strike = 1.0F - k * k * (3 - 2 * k); // come up a little
		}
		return 30.0F + 22.0F * depth * strike;
	}

	/** Wing slab between its ground (folded, {@code air} 0) and flight (spread, {@code air} 1) orientation. */
	private void fold(final ModelPart feathers, final Quaternionf ground, final Quaternionf flight, final Vector3f groundShift, final float air) {
		this.blend.set(ground).slerp(flight, air);
		this.blend.getEulerAnglesZYX(this.euler);
		feathers.xRot = this.euler.x;
		feathers.yRot = this.euler.y;
		feathers.zRot = this.euler.z;
		float ground01 = 1.0F - air;
		feathers.x = groundShift.x * ground01;
		feathers.y = groundShift.y * ground01;
		feathers.z = groundShift.z * ground01;
	}

	/** Raise (positive) or lower both wings, radians; positive {@code sweep} folds them back. */
	private void wings(final float raise, final float sweep) {
		this.rightWing.zRot = raise;
		this.leftWing.zRot = -raise;
		this.rightWing.yRot = sweep;
		this.leftWing.yRot = -sweep;
	}

	@Override
	public void setupAnim(final SongbirdRenderState state) {
		super.setupAnim(state);
		float air = Mth.clamp(state.air, 0.0F, 1.0F);
		this.fold(this.rightFeathers, RIGHT_GROUND, RIGHT_FLIGHT, RIGHT_GROUND_SHIFT, air);
		this.fold(this.leftFeathers, LEFT_GROUND, LEFT_FLIGHT, LEFT_GROUND_SHIFT, air);

		if (state.resting) {
			// Fluffed up on the perch: sunk onto the legs, wings folded.
			this.torso.y += 1.5F;
			this.leftLeg.visible = false;
			this.rightLeg.visible = false;
			return;
		}
		this.leftLeg.visible = true;
		this.rightLeg.visible = true;

		BirdPose pose = state.pose;
		if (!state.flying) {
			// Hopping walk: both legs together, a little body bob, tail flicking.
			float hop = Mth.cos(state.walkAnimationPos * 0.9F) * state.walkAnimationSpeed;
			this.leftLeg.xRot = hop * 0.8F;
			this.rightLeg.xRot = hop * 0.8F;
			this.body.y -= Math.max(0, hop) * 0.6F;
			this.tail.xRot = Mth.sin(state.ageInTicks * 0.2F) * 0.08F + hop * 0.15F;
			// Looking down tips the torso forward; scanning the ground leans it to one side. Legs stay upright.
			float pitch = Mth.clamp(state.xRot, -15.0F, 55.0F) * 0.9F;
			if (state.peck > 0.001F) {
				pitch = Mth.lerp(state.peck, pitch, peckPitch(state.ageInTicks, state.peckSeed));
			}
			this.torso.xRot = pitch * Mth.DEG_TO_RAD;
			this.torso.zRot = -state.lean * Mth.DEG_TO_RAD;
			return;
		}

		if (!pose.active) {
			// No flight pose (visuals off, or a server without flight-state packets): spread, plain wingbeats.
			this.fold(this.rightFeathers, RIGHT_GROUND, RIGHT_FLIGHT, RIGHT_GROUND_SHIFT, 1.0F);
			this.fold(this.leftFeathers, LEFT_GROUND, LEFT_FLIGHT, LEFT_GROUND_SHIFT, 1.0F);
			this.wings(Mth.sin(state.flap) * 0.8F, 0.0F);
			this.leftLeg.xRot = 1.0F;
			this.rightLeg.xRot = 1.0F;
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
		float beat = Mth.sin(pose.beat);
		float stroke = Mth.cos(pose.beat);

		// Wings: level in a glide (a touch of dihedral), beating in flapping flight and hover, swept back in a
		// dive, raised and swept forward in the landing flare.
		float raise = g * 0.12F + f * 0.85F * pose.power * beat + h * 1.0F * beat - d * 0.15F + fl * (0.45F + 0.25F * beat);
		float sweep = g * 0.05F + f * 0.2F * stroke + h * 0.35F * stroke + d * 0.95F - fl * 0.55F;
		this.wings(a * raise, a * sweep);

		// Legs tucked back in flight, reaching forward in the flare.
		float leg = (g + f + d) * 1.3F + h * 0.3F - fl * 0.9F;
		this.leftLeg.xRot = a * leg;
		this.rightLeg.xRot = a * leg;

		// Tail fans down to brake (hover, flare); level otherwise.
		this.tail.xRot = -a * (h + fl) * 0.55F;
	}
}
