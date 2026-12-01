package com.krovex.client.packmaker;

/** The web version's T(cv, frames, ft): a texture, possibly an animation strip of square frames. */
public record Tex(Img img, int frames, int ft) {
    public int w() { return img.w; }

    /** asTex(cv, ft): a tall image whose height is a whole number of squares is an animation. */
    public static Tex of(Img cv, int ft) {
        int fr = cv.h > cv.w && cv.h % cv.w == 0 ? cv.h / cv.w : 1;
        return new Tex(cv, fr, ft <= 0 ? 2 : ft);
    }

    public static Tex of(Img cv) { return of(cv, 2); }

    /** frameOf(tex, t): the frame shown at time t seconds (20 ticks a second, ft ticks a frame). */
    public int frameAt(double t) { return frames > 1 ? (int) Math.floor(t * 20 / ft) % frames : 0; }
}
