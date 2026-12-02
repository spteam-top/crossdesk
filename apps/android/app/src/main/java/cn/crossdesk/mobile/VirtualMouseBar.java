package cn.crossdesk.mobile;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.drawable.GradientDrawable;
import android.view.MotionEvent;
import android.view.View;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.TextView;

/**
 * One complete mouse graphic. The left button, wheel and right button are
 * transparent hot zones drawn on the mouse itself, and the palm rest is a large
 * grab area for repositioning. Touch ownership continues outside each key's
 * original bounds so a drag can keep going past the small button face.
 */
@SuppressLint("ViewConstructor")
final class VirtualMouseBar extends FrameLayout {
    // Mouse silhouette geometry, in dp, shared by the graphic and the hot zones.
    // SPLIT_Y is the bottom of the button band; wheel and both buttons share it.
    // BUTTON_TOP starts at the wheel's top edge so the seam and both button hot
    // zones line up with the wheel instead of hanging 3dp lower.
    private static final int PAD = 4, HALF_W = 48, BUTTON_TOP = 7, SPLIT_Y = 52;
    // Wheel keeps its 42dp length but sits centered between panel top and seam.
    private static final int WHEEL_TOP = BUTTON_TOP, WHEEL_H = 42;
    static final int WIDTH_DP = 112, HEIGHT_DP = 100;
    final FrameLayout dragHandle;
    final int pointerLift;
    private final Path pointer = new Path();
    private final Paint pointerPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RemoteMouseInput input;
    private final MobileUi ui;
    private final TextView[] keys = new TextView[3];
    private int generation;
    Runnable onCollapse;
    void setOnCollapse(Runnable value) { onCollapse = value; }

    VirtualMouseBar(MobileUi ui, RemoteMouseInput input) {
        super(ui.context); this.ui = ui; this.input = input;
        pointerLift = ui.dp(24);
        pointer.moveTo(0, 0);
        pointer.lineTo(1, 16); pointer.lineTo(5, 12);
        pointer.lineTo(9, 19); pointer.lineTo(12, 17);
        pointer.lineTo(8, 10); pointer.lineTo(15, 10);
        pointer.close();
        setMotionEventSplittingEnabled(true);
        setClipChildren(false); // let the collapse button hang off the top-right corner

        // The mouse picture fills the whole view; buttons sit on top of it.
        addView(new MouseGraphic(ui.context),
                new FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));

        keys[0] = key(L10n.tr("鼠标左键，按住并拖动，松开结束拖拽"), 0);
        keys[1] = key(L10n.tr("鼠标滚轮，上下滑动，可滑出按键范围"), 1);
        keys[2] = key(L10n.tr("鼠标右键，按住并拖动，松开结束拖拽"), 2);

        FrameLayout.LayoutParams left = new FrameLayout.LayoutParams(
                ui.dp(HALF_W), ui.dp(SPLIT_Y - BUTTON_TOP), Gravity.TOP | Gravity.LEFT);
        left.leftMargin = ui.dp(PAD); left.topMargin = ui.dp(BUTTON_TOP);
        addView(keys[0], left);

        FrameLayout.LayoutParams right = new FrameLayout.LayoutParams(
                ui.dp(HALF_W), ui.dp(SPLIT_Y - BUTTON_TOP), Gravity.TOP | Gravity.RIGHT);
        right.rightMargin = ui.dp(PAD); right.topMargin = ui.dp(BUTTON_TOP);
        addView(keys[2], right);

        FrameLayout.LayoutParams wheel = new FrameLayout.LayoutParams(
                ui.dp(34), ui.dp(WHEEL_H), Gravity.TOP | Gravity.CENTER_HORIZONTAL);
        wheel.topMargin = ui.dp(WHEEL_TOP);
        addView(keys[1], wheel);

        // Palm rest: a large, obvious grab area covering the lower half of the mouse.
        dragHandle = new FrameLayout(ui.context);
        dragHandle.setContentDescription(L10n.tr("按住鼠标图案拖动"));
        FrameLayout.LayoutParams palm = new FrameLayout.LayoutParams(
                LayoutParams.MATCH_PARENT, ui.dp(HEIGHT_DP - SPLIT_Y - PAD), Gravity.TOP);
        palm.topMargin = ui.dp(SPLIT_Y);
        addView(dragHandle, palm);

        // Collapse button: a small bare X straddling the top-right corner, same
        // spot as before, just smaller. Added last so it sits above the
        // right-button hot zone and consumes its own taps.
        TextView close = new TextView(ui.context);
        close.setText("×");
        close.setTextSize(16);
        close.setTextColor(Color.WHITE);
        close.setGravity(Gravity.CENTER);
        close.setContentDescription(L10n.tr("收起鼠标"));
        close.setBackground(null);
        close.setShadowLayer(2.5f, 0, 0, 0xFF000000); // bare X stays legible on any desktop
        FrameLayout.LayoutParams closeParams = new FrameLayout.LayoutParams(
                ui.dp(20), ui.dp(20), Gravity.TOP | Gravity.RIGHT);
        closeParams.rightMargin = ui.dp(-4); // X straddles the panel's top-right corner, nudged past the edge
        closeParams.topMargin = ui.dp(-10); // bottom edge stops at the button seam
        addView(close, closeParams);
        close.setOnClickListener(v -> { if (onCollapse != null) { cancelInput(); onCollapse.run(); } });

        input.didCancel = this::resetTouches;
        setContentDescription(L10n.tr("虚拟鼠标"));
    }

    void drawPointer(Canvas canvas, float tipX, float tipY) {
        int saved = canvas.save();
        float density = getResources().getDisplayMetrics().density;
        canvas.translate(tipX, tipY);
        canvas.scale(density, density);
        pointerPaint.setStrokeWidth(1f);
        pointerPaint.setColor(Color.BLACK);
        pointerPaint.setStyle(Paint.Style.STROKE);
        canvas.drawPath(pointer, pointerPaint);
        pointerPaint.setColor(Color.WHITE);
        pointerPaint.setStyle(Paint.Style.FILL);
        canvas.drawPath(pointer, pointerPaint);
        canvas.restoreToCount(saved);
    }

    @SuppressLint("ClickableViewAccessibility") // Touch sends real down/up; performClick serves accessibility only.
    private TextView key(String description, int index) {
        TextView key = index == 1 ? new WheelKey(ui) : new TextView(ui.context);
        key.setGravity(android.view.Gravity.CENTER);
        key.setContentDescription(description);
        key.setClickable(true); key.setFocusable(true);
        highlight(key, index, false);
        key.setOnClickListener(v -> {
            if (index == 1) { ((WheelKey)key).advance(ui.dp(10)); input.scroll(-1); }
            else { input.virtualButton(index == 0, true); input.virtualButton(index == 0, false); }
        });
        if (index == 1) {
            key.setAccessibilityDelegate(new View.AccessibilityDelegate() {
                @Override public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                    super.onInitializeAccessibilityNodeInfo(host, info);
                    info.setScrollable(true);
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD);
                    info.addAction(android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD);
                }
                @Override public boolean performAccessibilityAction(View host, int action, android.os.Bundle args) {
                    if (action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD || action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) {
                        int direction = action == android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ? -1 : 1;
                        ((WheelKey)key).advance(-direction * ui.dp(10));
                        input.scroll(direction); return true;
                    }
                    return super.performAccessibilityAction(host, action, args);
                }
            });
        }
        key.setOnTouchListener(new View.OnTouchListener() {
            int pointer = -1, startedGeneration;
            float lastX, lastY, remainder;
            @Override public boolean onTouch(View v, MotionEvent event) {
                int action = event.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    pointer = event.getPointerId(0); startedGeneration = generation;
                    lastX = event.getRawX(); lastY = event.getRawY(); remainder = 0;
                    highlight(key, index, true);
                    if (index != 1) input.virtualButton(index == 0, true);
                    return true;
                }
                if (startedGeneration != generation || pointer == -1) return true;
                if (action == MotionEvent.ACTION_MOVE) {
                    int p = event.findPointerIndex(pointer);
                    if (p < 0) return true;
                    // Use screen coordinates even if another finger moves the bar.
                    float x = event.getRawX() + (event.getX(p) - event.getX());
                    float y = event.getRawY() + (event.getY(p) - event.getY());
                    float dx = x - lastX, dy = y - lastY;
                    lastX = x; lastY = y;
                    if (index != 1) { input.drag(dx, dy); return true; }
                    ((WheelKey)key).advance(dy);
                    remainder += dy;
                    float step = ui.dp(10);
                    int ticks = (int)(remainder / step);
                    // Positive protocol wheel values scroll up; finger-down scrolls down.
                    for (int i = 0; i < Math.min(Math.abs(ticks), 32); i++) input.scroll(ticks > 0 ? -1 : 1);
                    remainder -= ticks * step;
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL ||
                    (action == MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.getActionIndex()) == pointer)) {
                    if (index != 1) input.virtualButton(index == 0, false);
                    pointer = -1; remainder = 0; highlight(key, index, false);
                }
                return true;
            }
        });
        return key;
    }

    // Transparent hot zones over the drawing: no square button faces. Pressing a
    // button half tints that half of the mouse; the wheel key draws its own treads.
    private void highlight(TextView key, int index, boolean pressed) {
        key.setPressed(pressed);
        if (index == 1) {
            key.setTextColor(pressed ? MobileUi.BLUE : 0xFF8A97A6);
            key.setBackground(null);
        } else {
            key.setTextColor(Color.TRANSPARENT);
            key.setBackground(pressed ? ui.background(0x446BB6F5, 8) : null);
        }
    }

    void cancelInput() {
        input.releaseAll();
    }

    private void resetTouches() {
        generation++;
        for (int i=0;i<keys.length;i++) if (keys[i] != null) highlight(keys[i], i, false);
    }

    /** A squared-off button panel: a rectangular body with clear seams splitting
     *  the left/right buttons, the palm rest and a central wheel slot. */
    @SuppressLint("ViewConstructor")
    private final class MouseGraphic extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint stroke = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Paint seam = new Paint(Paint.ANTI_ALIAS_FLAG);
        MouseGraphic(Context ctx) {
            super(ctx);
            fill.setColor(0xFFF4F6F9); fill.setStyle(Paint.Style.FILL);
            stroke.setColor(0xFF9AA7B5); stroke.setStyle(Paint.Style.STROKE);
            stroke.setStrokeWidth(1.4f);
            seam.setColor(0xFF6C7B8C); seam.setStyle(Paint.Style.STROKE);
            seam.setStrokeWidth(2.2f);
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float d = getResources().getDisplayMetrics().density;
            float cx = getWidth() / 2f, top = PAD * d, bottom = getHeight() - PAD * d;
            float halfW = Math.min(getWidth() / 2f - 6 * d, HALF_W * d);
            float splitY = SPLIT_Y * d;
            float left = cx - halfW, right = cx + halfW;
            float corner = 10 * d;
            // Square panel body: small even corners instead of a mouse silhouette.
            canvas.drawRoundRect(new RectF(left, top, right, bottom), corner, corner, fill);
            canvas.drawRoundRect(new RectF(left, top, right, bottom), corner, corner, stroke);
            // Clear seams: left vs right button (the seam ends with the wheel,
            // not below it), and buttons vs palm rest.
            canvas.drawLine(cx, BUTTON_TOP * d, cx, (WHEEL_TOP + WHEEL_H) * d, seam);
            canvas.drawLine(left + 4 * d, splitY, right - 4 * d, splitY, seam);
            // Rectangular wheel strip, slightly wider than the treads so the
            // scrolling lines stay fully inside the frame.
            float wh = 13 * d;
            canvas.drawRect(new RectF(cx - wh, WHEEL_TOP * d, cx + wh, (WHEEL_TOP + WHEEL_H) * d), seam);
        }
    }

    /** Flat, uniformly colored treads follow the finger, wrapping every 5 dp.
     *  The tread band is a plain rectangle, inset a little from the wheel slot. */
    private static final int TREAD_W = 22, TREAD_H = 38;
    private static final class WheelKey extends TextView {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path clip = new Path();
        private final float density;
        private float phase = 2;
        WheelKey(MobileUi ui) {
            super(ui.context); density = getResources().getDisplayMetrics().density;
            clip.addRect(new RectF(0,0,TREAD_W,TREAD_H),Path.Direction.CW);
        }
        void advance(float distance) {
            phase = (phase + distance / density * .65f) % 5;
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            canvas.save();
            canvas.translate((getWidth()-TREAD_W*density)/2f, (getHeight()-TREAD_H*density)/2f);
            canvas.scale(density,density);
            canvas.clipPath(clip);
            paint.setColor(getCurrentTextColor());
            for (int i=-1;i<=9;i++) {
                float y=i*5+phase;
                canvas.drawRect(0,y,TREAD_W,y+1.5f,paint);
            }
            canvas.restore();
        }
    }
    @Override protected void onDetachedFromWindow() { cancelInput(); super.onDetachedFromWindow(); }
    @Override public void onWindowFocusChanged(boolean focused) { super.onWindowFocusChanged(focused); if (!focused) cancelInput(); }
}
