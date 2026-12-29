package br.naldo.mesatela;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.RectF;
import android.os.Build;
import android.os.Bundle;
import android.view.Gravity;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** Mostra até onde a caneta chega e que tipo de entrada o Android está recebendo. */
public class TestActivity extends Activity {
    private Board board;
    private TextView info;
    private final RectF reach = new RectF();
    private boolean measured;
    private float maxPressure;
    private String device = "nenhum";
    private String tool = "-";
    private int source;

    @Override protected void onCreate(Bundle b) {
        super.onCreate(b);
        if (Build.VERSION.SDK_INT >= 28) {
            WindowManager.LayoutParams lp = getWindow().getAttributes();
            lp.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(lp);
        }
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);

        FrameLayout root = new FrameLayout(this);
        board = new Board();
        root.addView(board, -1, -1);

        LinearLayout panel = Ui.card(this);
        info = Ui.text(this, "", 14, Ui.TEXT);
        info.setGravity(Gravity.CENTER);
        panel.addView(info);
        LinearLayout r = new LinearLayout(this);
        r.addView(Ui.button(this, "Limpar", false, v -> clear()), Ui.cell(this, true));
        r.addView(Ui.button(this, "Copiar dados", false, v -> copy()), Ui.cell(this, false));
        r.addView(Ui.button(this, "Fechar", false, v -> finish()), Ui.cell(this, false));
        panel.addView(r, Ui.row(this, 10));
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        int m = Ui.dp(this, 24);
        lp.setMargins(m, 0, m, 0);
        root.addView(panel, lp);
        setContentView(root);
        update();
    }

    @Override public void onWindowFocusChanged(boolean focus) {
        super.onWindowFocusChanged(focus);
        if (focus) getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY | View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);
    }

    // Lidos na Activity para a medição continuar valendo por cima dos botões.
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        measure(e);
        return super.dispatchTouchEvent(e);
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) {
        if (e.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) measure(e);
        return super.dispatchGenericMotionEvent(e);
    }

    /** O dedo na tela não conta, só a mesa. */
    private static boolean fromTablet(MotionEvent e) {
        int t = e.getToolType(0);
        if (t == MotionEvent.TOOL_TYPE_STYLUS || t == MotionEvent.TOOL_TYPE_ERASER
                || t == MotionEvent.TOOL_TYPE_MOUSE) return true;
        InputDevice d = e.getDevice();
        return Build.VERSION.SDK_INT >= 29 && d != null && d.isExternal();
    }

    private void measure(MotionEvent e) {
        if (!fromTablet(e) || e.getActionMasked() == MotionEvent.ACTION_HOVER_EXIT) return;
        for (int i = 0; i < e.getHistorySize(); i++) add(e.getHistoricalX(i), e.getHistoricalY(i));
        add(e.getX(), e.getY());
        InputDevice d = e.getDevice();
        if (d != null) device = d.getName();
        source = e.getSource();
        tool = toolName(e.getToolType(0));
        if (e.getActionMasked() == MotionEvent.ACTION_MOVE)
            maxPressure = Math.max(maxPressure, e.getPressure());
        update();
        board.invalidate();
    }

    private void add(float x, float y) {
        if (!measured) { reach.set(x, y, x, y); measured = true; }
        else reach.union(x, y);
    }

    private static String toolName(int t) {
        switch (t) {
            case MotionEvent.TOOL_TYPE_STYLUS: return "caneta";
            case MotionEvent.TOOL_TYPE_ERASER: return "borracha";
            case MotionEvent.TOOL_TYPE_MOUSE: return "mouse";
            case MotionEvent.TOOL_TYPE_FINGER: return "toque";
            default: return "desconhecido";
        }
    }

    private int pct(float part, int all) { return all <= 0 ? 0 : Math.min(100, Math.round(part * 100 / all)); }

    private void update() {
        if (!measured) {
            info.setText("Passe a caneta por toda a borda da mesa, sem pular os cantos.");
            return;
        }
        int w = pct(reach.width(), board.getWidth()), h = pct(reach.height(), board.getHeight());
        info.setText(String.format(Locale.ROOT, "A caneta alcança %d%% da largura e %d%% da altura.%s\n%s, lida como %s",
                w, h, w >= 97 && h >= 97 ? "\nTela toda coberta." : "", device, tool));
    }

    private void clear() {
        measured = false;
        maxPressure = 0;
        board.wipe();
        update();
    }

    private void copy() {
        App app = (App) getApplication();
        Point p = app.screen.physical(), c = app.screen.current();
        StringBuilder s = new StringBuilder("Tablet Scale 2.6, correção " + (((App) getApplication()).pen.active ? "ligada" : "desligada") + "\n");
        s.append(Build.MANUFACTURER).append(' ').append(Build.MODEL)
                .append(", Android ").append(Build.VERSION.RELEASE).append('\n');
        s.append("Painel ").append(p.x).append('x').append(p.y)
                .append(", em uso ").append(c.x).append('x').append(c.y)
                .append(", rotação ").append(getWindowManager().getDefaultDisplay().getRotation() * 90).append('\n');
        s.append("Janela ").append(board.getWidth()).append('x').append(board.getHeight()).append('\n');
        s.append(measured ? "Alcance " + reach.toShortString() : "Sem medição").append('\n');
        s.append("Usado: ").append(device).append(", ").append(tool).append(", fonte 0x")
                .append(Integer.toHexString(source)).append(", pressão máx ").append(maxPressure).append('\n');
        s.append("Botões: ").append(app.pen.buttons()).append('\n');
        for (int id : InputDevice.getDeviceIds()) {
            InputDevice d = InputDevice.getDevice(id);
            if (d == null || d.isVirtual() || (d.getSources() & InputDevice.SOURCE_CLASS_POINTER) == 0) continue;
            s.append("- ").append(d.getName()).append(String.format(Locale.ROOT, " [%04x:%04x] fontes 0x%x",
                    d.getVendorId(), d.getProductId(), d.getSources()));
            InputDevice.MotionRange x = d.getMotionRange(MotionEvent.AXIS_X), y = d.getMotionRange(MotionEvent.AXIS_Y);
            if (x != null && y != null) s.append(" X ").append(x.getMin()).append("..").append(x.getMax())
                    .append(" Y ").append(y.getMin()).append("..").append(y.getMax())
                    .append(" res ").append(x.getResolution()).append('/').append(y.getResolution());
            s.append('\n');
        }
        getSystemService(ClipboardManager.class).setPrimaryClip(ClipData.newPlainText("Tablet Scale", s));
        Toast.makeText(this, "Dados copiados", Toast.LENGTH_SHORT).show();
    }

    private final class Board extends View {
        private Bitmap bmp;
        private Canvas canvas;
        private final Paint ink = new Paint(Paint.ANTI_ALIAS_FLAG), box = new Paint();
        private float lx, ly;

        Board() {
            super(TestActivity.this);
            setBackgroundColor(Ui.BG);
            ink.setStrokeCap(Paint.Cap.ROUND);
            box.setStyle(Paint.Style.STROKE);
            box.setColor(Ui.ACCENT);
            box.setStrokeWidth(Ui.dp(getContext(), 2));
        }

        void wipe() {
            if (bmp != null) bmp.eraseColor(0);
            invalidate();
        }

        @Override protected void onSizeChanged(int w, int h, int ow, int oh) {
            if (w <= 0 || h <= 0) return;
            bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
            canvas = new Canvas(bmp);
            measured = false;
            post(TestActivity.this::update);
        }

        @Override public boolean onTouchEvent(MotionEvent e) {
            if (canvas == null) return false;
            ink.setColor(fromTablet(e) ? Ui.TEXT : Ui.LINE);
            if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { lx = e.getX(); ly = e.getY(); }
            for (int i = 0; i < e.getHistorySize(); i++)
                line(e.getHistoricalX(i), e.getHistoricalY(i), e.getHistoricalPressure(i));
            line(e.getX(), e.getY(), e.getPressure());
            invalidate();
            return true;
        }

        private void line(float x, float y, float pressure) {
            ink.setStrokeWidth(Ui.dp(getContext(), 1 + 7 * Math.min(1, pressure)));
            canvas.drawLine(lx, ly, x, y, ink);
            lx = x;
            ly = y;
        }

        @Override protected void onDraw(Canvas c) {
            if (bmp != null) c.drawBitmap(bmp, 0, 0, null);
            if (measured) c.drawRect(reach, box);
        }
    }
}
