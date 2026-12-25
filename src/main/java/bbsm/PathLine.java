package bbsm;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.phys.Vec3;

/** A path that can be followed at any point along its length, so the drawn line glides instead of jumping. */
public final class PathLine {
	private static final int CURVE_STEPS = 24;
	private static final double TANGENT_LENGTH = 1.5;
	private static final double BLEND_STEP = 0.75;

	private final List<Vec3> points;
	/** Distance from the start to each point. */
	private final double[] along;

	public PathLine(List<Vec3> points) {
		if (points.isEmpty()) throw new IllegalArgumentException("empty path");
		this.points = List.copyOf(points);
		along = new double[points.size()];
		for (int i = 1; i < along.length; i++) along[i] = along[i - 1] + points.get(i - 1).distanceTo(points.get(i));
	}

	public double length() {
		return along[along.length - 1];
	}

	public Vec3 end() {
		return points.getLast();
	}

	/** How far along the path the closest point to a position is. */
	public double project(Vec3 position) {
		double best = 0, bestDistance = Double.MAX_VALUE;
		for (int i = 1; i < along.length; i++) {
			Vec3 from = points.get(i - 1), step = points.get(i).subtract(from);
			double lengthSquared = step.lengthSqr();
			double t = lengthSquared == 0 ? 0 : Math.clamp(position.subtract(from).dot(step) / lengthSquared, 0, 1);
			double distance = from.add(step.scale(t)).distanceToSqr(position);
			if (distance < bestDistance) {
				bestDistance = distance;
				best = along[i - 1] + (along[i] - along[i - 1]) * t;
			}
		}
		return best;
	}

	public double distanceTo(Vec3 position) {
		return at(project(position)).distanceTo(position);
	}

	public Vec3 at(double distance) {
		for (int i = 1; i < along.length; i++) {
			if (distance > along[i]) continue;
			double length = along[i] - along[i - 1];
			double t = length == 0 ? 0 : Math.max(0, distance - along[i - 1]) / length;
			return points.get(i - 1).lerp(points.get(i), t);
		}
		return end();
	}

	/**
	 * The line to draw: one curve from the anchor that flows into the path, then the rest of the path.
	 *
	 * @param from how far along the path the player is
	 * @param curve how far ahead the curve joins the path
	 */
	public List<Vec3> lead(Vec3 anchor, double from, double curve) {
		double join = Math.min(length(), from + curve);
		Vec3 joinPoint = at(join);
		Vec3 ahead = at(join + TANGENT_LENGTH).subtract(joinPoint);
		if (ahead.lengthSqr() < 1e-6) ahead = joinPoint.subtract(anchor);
		// Arriving in the path's own direction is what hides the seam.
		Vec3 control = joinPoint.subtract(ahead.normalize().scale(anchor.distanceTo(joinPoint) * 0.5));

		List<Vec3> result = new ArrayList<>();
		for (int i = 0; i <= CURVE_STEPS; i++) {
			double t = (double) i / CURVE_STEPS;
			result.add(anchor.lerp(control, t).lerp(control.lerp(joinPoint, t), t));
		}
		for (int i = 0; i < along.length; i++) if (along[i] > join) result.add(points.get(i));
		return result;
	}

	/** The first part of a line, for drawing it in. */
	public static List<Vec3> cut(List<Vec3> line, double length) {
		List<Vec3> result = new ArrayList<>();
		result.add(line.getFirst());
		for (int i = 1; i < line.size(); i++) {
			double step = line.get(i - 1).distanceTo(line.get(i));
			if (step >= length) {
				if (step > 0) result.add(line.get(i - 1).lerp(line.get(i), length / step));
				break;
			}
			length -= step;
			result.add(line.get(i));
		}
		return result;
	}

	/** Slides one line into another. */
	public static List<Vec3> blend(List<Vec3> from, List<Vec3> to, double t) {
		PathLine a = new PathLine(from), b = new PathLine(to);
		int steps = Math.max(1, (int) Math.ceil(b.length() / BLEND_STEP));
		List<Vec3> result = new ArrayList<>();
		for (int i = 0; i <= steps; i++) {
			double share = (double) i / steps;
			result.add(a.at(a.length() * share).lerp(b.at(b.length() * share), t));
		}
		return result;
	}

	/** Starts fast and settles gently. */
	public static double ease(double t) {
		double left = 1 - Math.clamp(t, 0, 1);
		return 1 - left * left * left;
	}
}
