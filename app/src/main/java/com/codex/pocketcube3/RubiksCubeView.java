package com.codex.pocketcube3;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.PointF;
import android.graphics.RectF;
import android.graphics.Shader;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

public class RubiksCubeView extends View {
    private static final int U = 0;
    private static final int D = 1;
    private static final int L = 2;
    private static final int R = 3;
    private static final int F = 4;
    private static final int B = 5;
    private static final int N = 3;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final int[][][] cube = new int[6][N][N];
    private final ArrayDeque<Move> history = new ArrayDeque<>();
    private final Random random = new Random();
    private final List<Button> buttons = new ArrayList<>();

    private float yaw = -36f;
    private float pitch = -25f;
    private float startX;
    private float startY;
    private float lastX;
    private float lastY;
    private long downAt;
    private boolean draggingCamera;
    private ValueAnimator animator;
    private int moveCount;
    private String toast = "";
    private long toastUntil;

    public RubiksCubeView(Context context) {
        super(context);
        setFocusable(true);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        resetCube();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        int w = getWidth();
        int h = getHeight();
        drawBackground(canvas, w, h);
        drawTitle(canvas, w);
        buildButtons(w, h);
        drawCube(canvas, w, h);
        drawHud(canvas, w, h);
        drawButtons(canvas);
        drawToast(canvas, w, h);
    }

    @Override
    public boolean onTouchEvent(MotionEvent event) {
        float x = event.getX();
        float y = event.getY();
        switch (event.getActionMasked()) {
            case MotionEvent.ACTION_DOWN:
                startX = lastX = x;
                startY = lastY = y;
                downAt = System.currentTimeMillis();
                draggingCamera = true;
                return true;
            case MotionEvent.ACTION_MOVE:
                if (draggingCamera) {
                    yaw += (x - lastX) * 0.35f;
                    pitch += (y - lastY) * 0.25f;
                    pitch = clamp(pitch, -70f, 35f);
                    lastX = x;
                    lastY = y;
                    invalidate();
                }
                return true;
            case MotionEvent.ACTION_UP:
                if (handleButtonTap(x, y)) {
                    draggingCamera = false;
                    return true;
                }
                float dx = x - startX;
                float dy = y - startY;
                boolean quick = System.currentTimeMillis() - downAt < 450;
                if (quick && Math.hypot(dx, dy) > dp(42)) {
                    handleSwipe(dx, dy, startX, startY);
                }
                draggingCamera = false;
                return true;
            default:
                return true;
        }
    }

    private void drawBackground(Canvas canvas, int w, int h) {
        LinearGradient gradient = new LinearGradient(0, 0, w, h, Color.rgb(16, 19, 24), Color.rgb(34, 43, 46), Shader.TileMode.CLAMP);
        paint.setShader(gradient);
        canvas.drawRect(0, 0, w, h, paint);
        paint.setShader(null);
        paint.setColor(Color.argb(55, 255, 255, 255));
        for (int i = 0; i < 9; i++) {
            float y = h * (0.18f + i * 0.075f);
            canvas.drawLine(w * 0.08f, y, w * 0.92f, y + dp(30), paint);
        }
    }

    private void drawTitle(Canvas canvas, int w) {
        textPaint.setTextSize(sp(26));
        textPaint.setFakeBoldText(true);
        textPaint.setColor(Color.WHITE);
        canvas.drawText("Pocket Cube 3", w / 2f, dp(58), textPaint);
        textPaint.setFakeBoldText(false);
    }

    private void drawHud(Canvas canvas, int w, int h) {
        textPaint.setTextSize(sp(14));
        textPaint.setColor(Color.rgb(219, 226, 221));
        String solved = isSolved() ? "SOLVED" : "MOVES " + moveCount;
        canvas.drawText(solved, w / 2f, h - dp(112), textPaint);
    }

    private void drawButtons(Canvas canvas) {
        for (Button button : buttons) {
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(button.fill);
            canvas.drawRoundRect(button.bounds, dp(7), dp(7), paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(dp(1));
            paint.setColor(Color.argb(85, 255, 255, 255));
            canvas.drawRoundRect(button.bounds, dp(7), dp(7), paint);
            paint.setStyle(Paint.Style.FILL);
            textPaint.setTextSize(sp(13));
            textPaint.setFakeBoldText(true);
            textPaint.setColor(Color.WHITE);
            Paint.FontMetrics fm = textPaint.getFontMetrics();
            float baseline = button.bounds.centerY() - (fm.ascent + fm.descent) / 2f;
            canvas.drawText(button.label, button.bounds.centerX(), baseline, textPaint);
            textPaint.setFakeBoldText(false);
        }
    }

    private void drawToast(Canvas canvas, int w, int h) {
        if (System.currentTimeMillis() > toastUntil || toast.isEmpty()) {
            return;
        }
        textPaint.setTextSize(sp(16));
        textPaint.setColor(Color.WHITE);
        paint.setColor(Color.argb(185, 18, 23, 28));
        RectF pill = new RectF(w * 0.16f, h - dp(166), w * 0.84f, h - dp(126));
        canvas.drawRoundRect(pill, dp(7), dp(7), paint);
        Paint.FontMetrics fm = textPaint.getFontMetrics();
        canvas.drawText(toast, pill.centerX(), pill.centerY() - (fm.ascent + fm.descent) / 2f, textPaint);
    }

    private void drawCube(Canvas canvas, int w, int h) {
        float size = Math.min(w * 0.72f, h * 0.39f);
        float scale = size / 4.2f;
        float cx = w / 2f;
        float cy = h * 0.45f;
        List<Tile> tiles = new ArrayList<>();
        addFaceTiles(tiles, F, 0, 0, 1, scale, cx, cy);
        addFaceTiles(tiles, R, 1, 0, 0, scale, cx, cy);
        addFaceTiles(tiles, U, 0, -1, 0, scale, cx, cy);
        addFaceTiles(tiles, L, -1, 0, 0, scale, cx, cy);
        addFaceTiles(tiles, D, 0, 1, 0, scale, cx, cy);
        addFaceTiles(tiles, B, 0, 0, -1, scale, cx, cy);
        Collections.sort(tiles, new Comparator<Tile>() {
            @Override
            public int compare(Tile left, Tile right) {
                return Float.compare(left.depth, right.depth);
            }
        });
        for (Tile tile : tiles) {
            drawTile(canvas, tile);
        }
    }

    private void addFaceTiles(List<Tile> tiles, int face, int nx, int ny, int nz, float scale, float cx, float cy) {
        for (int row = 0; row < N; row++) {
            for (int col = 0; col < N; col++) {
                Vec3[] corners = faceCorners(nx, ny, nz, row, col);
                PointF[] points = new PointF[4];
                float depth = 0f;
                for (int i = 0; i < 4; i++) {
                    Vec3 rotated = rotate(corners[i]);
                    points[i] = project(rotated, scale, cx, cy);
                    depth += rotated.z;
                }
                tiles.add(new Tile(points, depth / 4f, faceColor(cube[face][row][col]), shadeFor(face, row, col)));
            }
        }
    }

    private Vec3[] faceCorners(int nx, int ny, int nz, int row, int col) {
        float a = -1.5f + col;
        float b = -1.5f + row;
        float c = 1.5f;
        if (nz == 1) {
            return new Vec3[] { new Vec3(a, b, c), new Vec3(a + 1, b, c), new Vec3(a + 1, b + 1, c), new Vec3(a, b + 1, c) };
        }
        if (nz == -1) {
            return new Vec3[] { new Vec3(-a, b, -c), new Vec3(-a - 1, b, -c), new Vec3(-a - 1, b + 1, -c), new Vec3(-a, b + 1, -c) };
        }
        if (nx == 1) {
            return new Vec3[] { new Vec3(c, b, -a), new Vec3(c, b, -a - 1), new Vec3(c, b + 1, -a - 1), new Vec3(c, b + 1, -a) };
        }
        if (nx == -1) {
            return new Vec3[] { new Vec3(-c, b, a), new Vec3(-c, b, a + 1), new Vec3(-c, b + 1, a + 1), new Vec3(-c, b + 1, a) };
        }
        if (ny == -1) {
            return new Vec3[] { new Vec3(a, -c, -b), new Vec3(a + 1, -c, -b), new Vec3(a + 1, -c, -b - 1), new Vec3(a, -c, -b - 1) };
        }
        return new Vec3[] { new Vec3(a, c, b), new Vec3(a + 1, c, b), new Vec3(a + 1, c, b + 1), new Vec3(a, c, b + 1) };
    }

    private Vec3 rotate(Vec3 v) {
        double ry = Math.toRadians(yaw);
        double rx = Math.toRadians(pitch);
        double cosY = Math.cos(ry);
        double sinY = Math.sin(ry);
        double x1 = v.x * cosY + v.z * sinY;
        double z1 = -v.x * sinY + v.z * cosY;
        double cosX = Math.cos(rx);
        double sinX = Math.sin(rx);
        double y1 = v.y * cosX - z1 * sinX;
        double z2 = v.y * sinX + z1 * cosX;
        return new Vec3((float) x1, (float) y1, (float) z2);
    }

    private PointF project(Vec3 v, float scale, float cx, float cy) {
        float distance = 7.2f;
        float p = distance / (distance - v.z);
        return new PointF(cx + v.x * scale * p, cy + v.y * scale * p);
    }

    private void drawTile(Canvas canvas, Tile tile) {
        Path path = new Path();
        path.moveTo(tile.points[0].x, tile.points[0].y);
        for (int i = 1; i < tile.points.length; i++) {
            path.lineTo(tile.points[i].x, tile.points[i].y);
        }
        path.close();
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(applyShade(tile.color, tile.shade));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(dp(2));
        paint.setColor(Color.rgb(22, 24, 28));
        canvas.drawPath(path, paint);
        paint.setStyle(Paint.Style.FILL);
    }

    private void buildButtons(int w, int h) {
        buttons.clear();
        float margin = dp(18);
        float gap = dp(8);
        float y = h - dp(84);
        float bh = dp(46);
        float bw = (w - margin * 2 - gap * 3) / 4f;
        buttons.add(new Button("SCRAMBLE", new RectF(margin, y, margin + bw, y + bh), 0));
        buttons.add(new Button("UNDO", new RectF(margin + (bw + gap), y, margin + bw * 2 + gap, y + bh), 1));
        buttons.add(new Button("RESET", new RectF(margin + (bw + gap) * 2, y, margin + bw * 3 + gap * 2, y + bh), 2));
        buttons.add(new Button("HINT", new RectF(margin + (bw + gap) * 3, y, margin + bw * 4 + gap * 3, y + bh), 3));
    }

    private boolean handleButtonTap(float x, float y) {
        for (Button button : buttons) {
            if (button.bounds.contains(x, y)) {
                if (button.action == 0) {
                    scramble();
                } else if (button.action == 1) {
                    undo();
                } else if (button.action == 2) {
                    resetCube();
                    history.clear();
                    moveCount = 0;
                    showToast("Reset");
                } else {
                    showToast("Swipe cube: U/D/L/R/F turns");
                }
                invalidate();
                return true;
            }
        }
        return false;
    }

    private void handleSwipe(float dx, float dy, float x, float y) {
        int face;
        boolean clockwise;
        if (Math.abs(dx) > Math.abs(dy)) {
            face = y < getHeight() * 0.45f ? U : F;
            clockwise = dx > 0;
        } else {
            face = x < getWidth() * 0.5f ? L : R;
            clockwise = dy < 0;
        }
        applyMove(new Move(face, clockwise), true);
    }

    private void scramble() {
        history.clear();
        int lastFace = -1;
        for (int i = 0; i < 24; i++) {
            int face;
            do {
                face = random.nextInt(6);
            } while (face == lastFace);
            lastFace = face;
            applyMove(new Move(face, random.nextBoolean()), false);
        }
        moveCount = 0;
        showToast("Scrambled");
        animateCamera();
    }

    private void undo() {
        if (history.isEmpty()) {
            showToast("No moves");
            return;
        }
        Move last = history.removeLast();
        rotateFace(last.face, !last.clockwise);
        moveCount = Math.max(0, moveCount - 1);
        showToast("Undo");
    }

    private void applyMove(Move move, boolean track) {
        rotateFace(move.face, move.clockwise);
        if (track) {
            history.addLast(move);
            moveCount++;
            if (isSolved()) {
                showToast("Solved in " + moveCount + " moves");
            }
        }
        invalidate();
    }

    private void rotateFace(int face, boolean clockwise) {
        if (!clockwise) {
            rotateFace(face, true);
            rotateFace(face, true);
            rotateFace(face, true);
            return;
        }
        rotateMatrixClockwise(cube[face]);
        int[] t;
        switch (face) {
            case U:
                t = row(F, 0);
                setRow(F, 0, row(R, 0));
                setRow(R, 0, row(B, 0));
                setRow(B, 0, row(L, 0));
                setRow(L, 0, t);
                break;
            case D:
                t = row(F, 2);
                setRow(F, 2, row(L, 2));
                setRow(L, 2, row(B, 2));
                setRow(B, 2, row(R, 2));
                setRow(R, 2, t);
                break;
            case L:
                t = col(F, 0);
                setCol(F, 0, col(U, 0));
                setCol(U, 0, rev(col(B, 2)));
                setCol(B, 2, rev(col(D, 0)));
                setCol(D, 0, t);
                break;
            case R:
                t = col(F, 2);
                setCol(F, 2, col(D, 2));
                setCol(D, 2, rev(col(B, 0)));
                setCol(B, 0, rev(col(U, 2)));
                setCol(U, 2, t);
                break;
            case F:
                t = row(U, 2);
                setRow(U, 2, rev(col(L, 2)));
                setCol(L, 2, row(D, 0));
                setRow(D, 0, rev(col(R, 0)));
                setCol(R, 0, t);
                break;
            case B:
                t = row(U, 0);
                setRow(U, 0, col(R, 2));
                setCol(R, 2, rev(row(D, 2)));
                setRow(D, 2, col(L, 0));
                setCol(L, 0, rev(t));
                break;
            default:
                break;
        }
    }

    private void resetCube() {
        for (int face = 0; face < 6; face++) {
            for (int row = 0; row < N; row++) {
                for (int col = 0; col < N; col++) {
                    cube[face][row][col] = face;
                }
            }
        }
        invalidate();
    }

    private boolean isSolved() {
        for (int face = 0; face < 6; face++) {
            int color = cube[face][0][0];
            for (int row = 0; row < N; row++) {
                for (int col = 0; col < N; col++) {
                    if (cube[face][row][col] != color) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    private void rotateMatrixClockwise(int[][] matrix) {
        int[][] copy = new int[N][N];
        for (int row = 0; row < N; row++) {
            for (int col = 0; col < N; col++) {
                copy[col][N - 1 - row] = matrix[row][col];
            }
        }
        for (int row = 0; row < N; row++) {
            System.arraycopy(copy[row], 0, matrix[row], 0, N);
        }
    }

    private int[] row(int face, int row) {
        int[] out = new int[N];
        System.arraycopy(cube[face][row], 0, out, 0, N);
        return out;
    }

    private void setRow(int face, int row, int[] values) {
        System.arraycopy(values, 0, cube[face][row], 0, N);
    }

    private int[] col(int face, int col) {
        int[] out = new int[N];
        for (int row = 0; row < N; row++) {
            out[row] = cube[face][row][col];
        }
        return out;
    }

    private void setCol(int face, int col, int[] values) {
        for (int row = 0; row < N; row++) {
            cube[face][row][col] = values[row];
        }
    }

    private int[] rev(int[] values) {
        return new int[] { values[2], values[1], values[0] };
    }

    private int faceColor(int face) {
        switch (face) {
            case U:
                return Color.rgb(246, 246, 238);
            case D:
                return Color.rgb(250, 206, 46);
            case L:
                return Color.rgb(34, 129, 214);
            case R:
                return Color.rgb(30, 177, 91);
            case F:
                return Color.rgb(224, 50, 44);
            case B:
                return Color.rgb(239, 121, 34);
            default:
                return Color.GRAY;
        }
    }

    private float shadeFor(int face, int row, int col) {
        return 0.82f + ((face + row + col) % 3) * 0.06f;
    }

    private int applyShade(int color, float shade) {
        return Color.rgb((int) (Color.red(color) * shade), (int) (Color.green(color) * shade), (int) (Color.blue(color) * shade));
    }

    private void showToast(String message) {
        toast = message;
        toastUntil = System.currentTimeMillis() + 1500;
    }

    private void animateCamera() {
        if (animator != null) {
            animator.cancel();
        }
        float from = yaw;
        animator = ValueAnimator.ofFloat(from, from + 18f);
        animator.setDuration(360);
        animator.setInterpolator(new DecelerateInterpolator());
        animator.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator animation) {
                yaw = (Float) animation.getAnimatedValue();
                invalidate();
            }
        });
        animator.start();
    }

    private float dp(float value) {
        return value * getResources().getDisplayMetrics().density;
    }

    private float sp(float value) {
        return value * getResources().getDisplayMetrics().scaledDensity;
    }

    private float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }

    private static class Vec3 {
        final float x;
        final float y;
        final float z;

        Vec3(float x, float y, float z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }
    }

    private static class Tile {
        final PointF[] points;
        final float depth;
        final int color;
        final float shade;

        Tile(PointF[] points, float depth, int color, float shade) {
            this.points = points;
            this.depth = depth;
            this.color = color;
            this.shade = shade;
        }
    }

    private static class Move {
        final int face;
        final boolean clockwise;

        Move(int face, boolean clockwise) {
            this.face = face;
            this.clockwise = clockwise;
        }
    }

    private class Button {
        final String label;
        final RectF bounds;
        final int action;
        final int fill;

        Button(String label, RectF bounds, int action) {
            this.label = label;
            this.bounds = bounds;
            this.action = action;
            this.fill = action == 0 ? Color.rgb(32, 109, 106) : Color.rgb(42, 48, 56);
        }
    }
}
