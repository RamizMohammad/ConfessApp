package in.mohammad.ramiz.confess.ui.components;

import android.content.Context;

import androidx.annotation.NonNull;

import java.util.Random;

import in.mohammad.ramiz.confess.R;

/**
 * Ready-made avatars to pick in one tap (sign-up, Edit profile, the studio's "Looks"), each one
 * editable afterwards. Names live in R.array.avatar_looks, in the same order — add new looks at
 * the end of both.
 */
public final class AvatarGallery {

    private static final String[] LOOKS = {
            "av1:k1.a0.h6.c0.e5.i1.b0.n0.m11.s1.f0.r1.g1.x0.y2.o5.d23.p1.z1.u3",
            "av1:k4.a1.h4.c1.e0.i0.b0.n1.m1.s0.f0.r0.g0.x0.y5.o9.d18.p6.z0.u6",
            "av1:k2.a3.h16.c2.e0.i2.b0.n0.m11.s0.f0.r3.g1.x0.y4.o6.d2.p0.z0.u4",
            "av1:k3.a4.h2.c0.e11.i0.b4.n2.m2.s0.f7.r0.g2.x0.y2.o5.d19.p7.z0.u6",
            "av1:k3.a0.h13.c3.e7.i1.b0.n0.m11.s1.f0.r2.g0.x0.y0.o8.d15.p5.z3.u3",
            "av1:k5.a6.h2.c1.e3.i0.b0.n0.m7.s0.f2.r0.g0.x0.y5.o1.d17.p0.z0.u8",
            "av1:k2.a2.h8.c7.e6.i0.b5.n0.m4.s0.f0.r0.g0.x2.y2.o3.d12.p3.z0.u7",
            "av1:k6.a0.h2.c13.e0.i0.b0.n1.m11.s2.f0.r0.g0.x7.y0.o16.d7.p9.z1.u3",
            "av1:k5.a4.h1.c7.e0.i0.b4.n0.m11.s0.f4.r0.g0.x8.y5.o0.d8.p8.z0.u8",
            "av1:k2.a0.h7.c2.e0.i3.b0.n0.m1.s5.f0.r1.g5.x0.y3.o6.d14.p11.z0.u3",
            "av1:k4.a1.h3.c6.e11.i0.b0.n0.m11.s0.f7.r0.g0.x0.y2.o2.d10.p10.z4.u6",
            "av1:k2.a2.h19.c0.e7.i0.b2.n2.m8.s0.f0.r0.g3.x0.y6.o5.d11.p4.z5.u6",
            "av1:k8.a0.h14.c12.e7.i4.b0.n0.m11.s6.f0.r1.g0.x0.y1.o14.d16.p1.z1.u4",
            "av1:k1.a5.h16.c1.e3.i0.b0.n0.m0.s0.f0.r0.g7.x0.y4.o15.d15.p5.z3.u3",
            "av1:k5.a4.h1.c1.e0.i0.b4.n0.m1.s0.f7.r0.g0.x1.y1.o5.d20.p0.z0.u6",
            "av1:k2.a2.h3.c1.e3.i0.b0.n0.m4.s0.f3.r0.g1.x6.y4.o5.d21.p0.z0.u7",
            "av1:k0.a1.h7.c4.e7.i4.b0.n0.m11.s1.f0.r0.g1.x0.y7.o1.d14.p2.z0.u5",
            "av1:k3.a0.h10.c0.e8.i0.b0.n0.m4.s0.f0.r2.g4.x0.y6.o5.d23.p10.z1.u3",
            "av1:k4.a0.h6.c0.e0.i0.b0.n0.m6.s5.f0.r3.g0.x9.y5.o17.d17.p6.z1.u3",
            "av1:k0.a0.h11.c10.e1.i4.b0.n0.m3.s4.f0.r0.g0.x1.y7.o4.d22.p0.z4.u0",
            "av1:k3.a0.h4.c2.e9.i0.b0.n0.m11.s0.f0.r0.g0.x3.y2.o14.d16.p4.z5.u1",
            "av1:k1.a0.h13.c5.e7.i3.b0.n0.m11.s1.f0.r3.g0.x9.y0.o8.d13.p11.z2.u3",
            "av1:k2.a5.h12.c8.e8.i0.b3.n0.m4.s0.f0.r5.g0.x0.y6.o5.d21.p7.z0.u7",
            "av1:k6.a6.h15.c0.e0.i0.b0.n0.m1.s0.f0.r2.g0.x0.y2.o0.d18.p2.z0.u5",
            "av1:k7.a0.h9.c0.e10.i0.b0.n0.m3.s0.f0.r0.g0.x0.y1.o4.d16.p1.z1.u0",
            "av1:k9.a5.h18.c3.e0.i3.b0.n0.m11.s1.f0.r0.g0.x0.y0.o16.d19.p4.z2.u4",
            "av1:k10.a3.h16.c11.e5.i0.b0.n0.m1.s3.f0.r3.g0.x0.y5.o8.d12.p11.z2.u3",
            "av1:k11.a4.h9.c1.e0.i0.b1.n0.m11.s0.f4.r0.g0.x0.y2.o12.d17.p0.z0.u8",
            "av1:k0.a5.h17.c0.e8.i0.b4.n0.m4.s0.f0.r4.g6.x0.y4.o5.d22.p7.z0.u7",
            "av1:k5.a0.h6.c1.e0.i0.b0.n0.m11.s0.f0.r0.g0.x4.y0.o12.d20.p0.z2.u3",
            "av1:k2.a0.h11.c0.e3.i0.b0.n0.m2.s0.f0.r0.g0.x11.y2.o15.d7.p0.z0.u0",
            "av1:k4.a1.h5.c4.e0.i0.b0.n0.m1.s1.f0.r1.g0.x0.y3.o17.d17.p8.z0.u5",
            "av1:k3.a0.h0.c1.e9.i0.b0.n0.m11.s0.f1.r0.g0.x0.y4.o1.d14.p4.z5.u6",
            "av1:k8.a0.h8.c12.e6.i0.b0.n0.m6.s6.f0.r0.g7.x0.y1.o8.d21.p6.z2.u0",
            "av1:k9.a3.h10.c11.e0.i2.b0.n0.m4.s0.f0.r0.g0.x5.y6.o12.d18.p9.z0.u4",
            "av1:k1.a3.h13.c14.e7.i5.b0.n0.m11.s0.f0.r3.g0.x0.y5.o6.d16.p1.z1.u3",
    };

    private AvatarGallery() { }

    public static int size() {
        return LOOKS.length;
    }

    @NonNull
    public static String spec(int i) {
        return LOOKS[Math.floorMod(i, LOOKS.length)];
    }

    /** Whose look it is: 0 neutral, 1 female, 2 male. */
    public static int build(int i) {
        return AvatarSpec.build(AvatarSpec.parse(spec(i)).get(AvatarSpec.Part.BODY));
    }

    @NonNull
    public static String name(@NonNull Context ctx, int i) {
        String[] names = ctx.getResources().getStringArray(R.array.avatar_looks);
        int k = Math.floorMod(i, LOOKS.length);
        return k < names.length ? names[k] : "";
    }

    /** Which look this avatar is, or -1. */
    public static int indexOf(String spec) {
        if (!AvatarSpec.isSpec(spec)) return -1;
        String norm = AvatarSpec.parse(spec).encode();                         // LOOKS are written the way encode() does
        for (int i = 0; i < LOOKS.length; i++) if (LOOKS[i].equals(norm)) return i;
        return -1;
    }

    /** A random look, never {@code not} (pass -1 for any). */
    public static int random(@NonNull Random r, int not) {
        if (LOOKS.length < 2) return 0;
        int i;
        do { i = r.nextInt(LOOKS.length); } while (i == not);
        return i;
    }
}
