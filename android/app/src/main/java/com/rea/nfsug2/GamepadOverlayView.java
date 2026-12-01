package com.rea.nfsug2;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.util.SparseIntArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;

/**
 * Multi-touch on-screen Xbox controller drawn over the game surface.
 *
 * Left: LB, D-pad and a floating left stick (anywhere on the free left half).
 * Right: RB, the A/B/X/Y diamond, and RT/LT as large thumb buttons (gas and
 * brake sit side by side so a finger can slide between them). Top centre:
 * Back and Start. What each control does in the game (driving or menus) is
 * decided natively (platform/input.cpp); the small caption shows it.
 *
 * Fingers may slide between buttons without lifting.
 */
public class GamepadOverlayView extends View {
    private static final int OWNER_NONE = -1;
    private static final int OWNER_STICK = -2;

    private static final int TRIGGER_NONE = 0, TRIGGER_LT = 1, TRIGGER_RT = 2;

    /** One circular button. Positions are fractions of the view width/height, radius of the height. */
    private static final class Btn {
        final String label;
        final String driveCaption, menuCaption;
        final int bit;      // NativeBridge.BTN_* or 0
        final int trigger;  // TRIGGER_*
        final int tint;     // ring colour
        final float fx, fy, fr;
        float cx, cy, r;
        int pressCount;

        Btn(String label, String driveCaption, String menuCaption, int bit, int trigger, int tint,
            float fx, float fy, float fr) {
            this.label = label;
            this.driveCaption = driveCaption;
            this.menuCaption = menuCaption;
            this.bit = bit;
            this.trigger = trigger;
            this.tint = tint;
            this.fx = fx;
            this.fy = fy;
            this.fr = fr;
        }
    }

    private static final int WHITE = Color.WHITE;
    private static final int GREEN = Color.rgb(96, 200, 72);
    private static final int RED = Color.rgb(232, 72, 64);
    private static final int BLUE = Color.rgb(64, 140, 240);
    private static final int YELLOW = Color.rgb(248, 200, 48);

    private final Btn[] btns = {
            // Shoulders
            new Btn("LB", "GEAR −", "L1", NativeBridge.BTN_LB, TRIGGER_NONE, WHITE, 0.065f, 0.13f, 0.065f),
            new Btn("RB", "GEAR +", "R1", NativeBridge.BTN_RB, TRIGGER_NONE, WHITE, 0.935f, 0.13f, 0.065f),
            // Triggers: thumb buttons, bottom right
            new Btn("LT", "BRAKE", "", 0, TRIGGER_LT, WHITE, 0.745f, 0.80f, 0.105f),
            new Btn("RT", "GAS", "", 0, TRIGGER_RT, WHITE, 0.905f, 0.72f, 0.125f),
            // Face buttons
            new Btn("Y", "CAMERA", "", NativeBridge.BTN_Y, TRIGGER_NONE, YELLOW, 0.815f, 0.29f, 0.065f),
            new Btn("X", "LOOK BK", "", NativeBridge.BTN_X, TRIGGER_NONE, BLUE, 0.745f, 0.42f, 0.065f),
            new Btn("B", "NITRO", "BACK", NativeBridge.BTN_B, TRIGGER_NONE, RED, 0.885f, 0.42f, 0.065f),
            new Btn("A", "E-BRAKE", "SELECT", NativeBridge.BTN_A, TRIGGER_NONE, GREEN, 0.815f, 0.55f, 0.065f),
            // D-pad
            new Btn("▲", "ENGAGE", "", NativeBridge.BTN_DPAD_UP, TRIGGER_NONE, WHITE, 0.115f, 0.36f, 0.055f),
            new Btn("▼", "LEGEND", "", NativeBridge.BTN_DPAD_DOWN, TRIGGER_NONE, WHITE, 0.115f, 0.58f, 0.055f),
            new Btn("◀", "MAP", "", NativeBridge.BTN_DPAD_LEFT, TRIGGER_NONE, WHITE, 0.055f, 0.47f, 0.055f),
            new Btn("▶", "SMS", "", NativeBridge.BTN_DPAD_RIGHT, TRIGGER_NONE, WHITE, 0.175f, 0.47f, 0.055f),
            // Back / Start
            new Btn("BACK", "RESET", "QUIT", NativeBridge.BTN_BACK, TRIGGER_NONE, WHITE, 0.43f, 0.09f, 0.055f),
            new Btn("START", "PAUSE", "", NativeBridge.BTN_START, TRIGGER_NONE, WHITE, 0.57f, 0.09f, 0.055f),
    };

    private final SparseIntArray owner = new SparseIntArray();
    private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint text = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint caption = new Paint(Paint.ANTI_ALIAS_FLAG);

    private int stickPointer = -1;
    private float stickOx, stickOy, stickX, stickY, stickR;
    private int lastButtons;
    private float lastLx, lastLy, lastLt, lastRt;
    private boolean driving;

    /** Follows the game's control context so the captions match what each button does. */
    private final Runnable contextPoll = new Runnable() {
        @Override
        public void run() {
            boolean d = NativeBridge.isDriving();
            if (d != driving) {
                driving = d;
                invalidate();
            }
            postDelayed(this, 250);
        }
    };

    public GamepadOverlayView(Context ctx) {
        super(ctx);
        stroke.setStyle(Paint.Style.STROKE);
        stroke.setStrokeWidth(4f);
        text.setColor(Color.WHITE);
        text.setTextAlign(Paint.Align.CENTER);
        text.setFakeBoldText(true);
        caption.setColor(Color.argb(210, 255, 255, 255));
        caption.setTextAlign(Paint.Align.CENTER);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        post(contextPoll);
    }

    @Override
    protected void onDetachedFromWindow() {
        removeCallbacks(contextPoll);
        super.onDetachedFromWindow();
    }

    @Override
    protected void onSizeChanged(int w, int h, int ow, int oh) {
        for (Btn b : btns) {
            b.cx = b.fx * w;
            b.cy = b.fy * h;
            b.r = b.fr * h;
        }
        stickR = 0.15f * h;
        text.setTextSize(0.038f * h);
        caption.setTextSize(0.021f * h);
    }

    private Btn hit(float x, float y) {
        Btn best = null;
        float bestD = Float.MAX_VALUE;
        for (Btn b : btns) {
            float dx = x - b.cx, dy = y - b.cy;
            float d = dx * dx + dy * dy;
            float rr = b.r * 1.2f;
            if (d <= rr * rr && d < bestD) {
                best = b;
                bestD = d;
            }
        }
        return best;
    }

    private int indexOf(Btn b) {
        for (int i = 0; i < btns.length; i++) if (btns[i] == b) return i;
        return OWNER_NONE;
    }

    private void release(int pointerId) {
        int o = owner.get(pointerId, OWNER_NONE);
        if (o >= 0) btns[o].pressCount--;
        if (o == OWNER_STICK) {
            stickPointer = -1;
            stickX = stickY = 0f;
        }
        owner.delete(pointerId);
    }

    private void pressButton(Btn b) {
        if (b.pressCount++ == 0) performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
    }

    private void press(int pointerId, float x, float y) {
        Btn b = hit(x, y);
        if (b != null) {
            pressButton(b);
            owner.put(pointerId, indexOf(b));
        } else if (x < getWidth() * 0.5f && y > getHeight() * 0.25f && stickPointer < 0) {
            stickPointer = pointerId;
            stickOx = x;
            stickOy = y;
            stickX = stickY = 0f;
            owner.put(pointerId, OWNER_STICK);
        } else {
            owner.put(pointerId, OWNER_NONE);
        }
    }

    private void move(int pointerId, float x, float y) {
        int o = owner.get(pointerId, OWNER_NONE);
        if (o == OWNER_STICK) {
            float dx = (x - stickOx) / stickR, dy = (y - stickOy) / stickR;
            float len = (float) Math.sqrt(dx * dx + dy * dy);
            if (len > 1f) { dx /= len; dy /= len; }
            stickX = dx;
            stickY = dy;
        } else if (o >= 0) {
            Btn now = hit(x, y);
            if (now != btns[o]) {
                btns[o].pressCount--;
                if (now != null) {
                    pressButton(now);
                    owner.put(pointerId, indexOf(now));
                } else {
                    owner.put(pointerId, OWNER_NONE);
                }
            }
        } else if (o == OWNER_NONE) {
            Btn now = hit(x, y);
            if (now != null) {
                pressButton(now);
                owner.put(pointerId, indexOf(now));
            }
        }
    }

    @Override
    public boolean onTouchEvent(MotionEvent ev) {
        int action = ev.getActionMasked();
        int idx = ev.getActionIndex();
        switch (action) {
            case MotionEvent.ACTION_DOWN:
            case MotionEvent.ACTION_POINTER_DOWN:
                press(ev.getPointerId(idx), ev.getX(idx), ev.getY(idx));
                break;
            case MotionEvent.ACTION_MOVE:
                for (int i = 0; i < ev.getPointerCount(); i++) {
                    move(ev.getPointerId(i), ev.getX(i), ev.getY(i));
                }
                break;
            case MotionEvent.ACTION_UP:
            case MotionEvent.ACTION_POINTER_UP:
                release(ev.getPointerId(idx));
                break;
            case MotionEvent.ACTION_CANCEL:
                for (int i = 0; i < ev.getPointerCount(); i++) release(ev.getPointerId(i));
                break;
            default:
                return true;
        }
        publish();
        invalidate();
        return true;
    }

    /** Clears all touches, e.g. when the overlay is hidden mid-press. */
    public void reset() {
        owner.clear();
        for (Btn b : btns) b.pressCount = 0;
        stickPointer = -1;
        stickX = stickY = 0f;
        publish();
        invalidate();
    }

    private void publish() {
        int buttons = 0;
        float lt = 0f, rt = 0f;
        for (Btn b : btns) {
            if (b.pressCount <= 0) continue;
            buttons |= b.bit;
            if (b.trigger == TRIGGER_LT) lt = 1f;
            if (b.trigger == TRIGGER_RT) rt = 1f;
        }
        if (buttons != lastButtons || stickX != lastLx || stickY != lastLy || lt != lastLt || rt != lastRt) {
            lastButtons = buttons;
            lastLx = stickX;
            lastLy = stickY;
            lastLt = lt;
            lastRt = rt;
            NativeBridge.setPadState(NativeBridge.SOURCE_TOUCH, buttons, stickX, stickY, 0f, 0f, lt, rt);
        }
    }

    @Override
    protected void onDraw(Canvas c) {
        for (Btn b : btns) {
            boolean on = b.pressCount > 0;
            fill.setColor(on ? Color.argb(150, 255, 170, 40) : Color.argb(70, 255, 255, 255));
            stroke.setColor(b.tint);
            stroke.setAlpha(on ? 240 : 160);
            c.drawCircle(b.cx, b.cy, b.r, fill);
            c.drawCircle(b.cx, b.cy, b.r, stroke);
            String cap = driving ? b.driveCaption : b.menuCaption;
            float labelY = b.cy - (text.descent() + text.ascent()) / 2f;
            if (cap.isEmpty()) {
                c.drawText(b.label, b.cx, labelY, text);
            } else {
                c.drawText(b.label, b.cx, labelY - caption.getTextSize() * 0.55f, text);
                c.drawText(cap, b.cx, labelY + caption.getTextSize() * 0.95f, caption);
            }
        }
        if (stickPointer >= 0) {
            fill.setColor(Color.argb(50, 255, 255, 255));
            stroke.setColor(Color.argb(140, 255, 255, 255));
            c.drawCircle(stickOx, stickOy, stickR, fill);
            c.drawCircle(stickOx, stickOy, stickR, stroke);
            fill.setColor(Color.argb(170, 255, 170, 40));
            c.drawCircle(stickOx + stickX * stickR, stickOy + stickY * stickR, stickR * 0.42f, fill);
        } else {
            // Hint where the stick lives.
            float hx = getWidth() * 0.30f, hy = getHeight() * 0.74f;
            stroke.setColor(Color.argb(60, 255, 255, 255));
            c.drawCircle(hx, hy, stickR, stroke);
            c.drawText("LS", hx, hy, text);
            c.drawText(driving ? "STEER" : "MOVE", hx, hy + caption.getTextSize() * 1.6f, caption);
        }
    }
}
