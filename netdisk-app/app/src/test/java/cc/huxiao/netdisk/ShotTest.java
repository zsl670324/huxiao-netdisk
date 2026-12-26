package cc.huxiao.netdisk;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.RecyclerView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;

import java.io.FileOutputStream;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, qualifiers = "w411dp-h914dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public class ShotTest {

    static void render(MainActivity a, List items, String used) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod("render", List.class, String.class);
        m.setAccessible(true);
        m.invoke(a, items, used);
    }

    static List<MainActivity.Item> items(int n, String nameFmt, String time) {
        List<MainActivity.Item> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            MainActivity.Item it = new MainActivity.Item();
            it.name = String.format(nameFmt, i);
            it.sizeStr = (i + 1) * 12 + " KB";
            it.timeStr = time;
            out.add(it);
        }
        return out;
    }

    static void shoot(MainActivity a, String path) throws Exception {
        View decor = a.getWindow().getDecorView();
        int w = 1080, h = 2400;
        decor.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                      View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        decor.layout(0, 0, w, h);
        Bitmap bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        decor.draw(c);
        try (FileOutputStream fo = new FileOutputStream(path)) {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, fo);
        }
        System.out.println("SHOT " + path + " size=" + bmp.getWidth() + "x" + bmp.getHeight());
        Field lf = MainActivity.class.getDeclaredField("listView");
        lf.setAccessible(true);
        RecyclerView rv = (RecyclerView) lf.get(a);
        System.out.println("  rv h=" + rv.getHeight() + " children=" + rv.getChildCount());
        // 容器层级高度诊断
        View decor0 = a.getWindow().getDecorView();
        android.view.ViewGroup content = a.findViewById(android.R.id.content);
        dumpHeights(content, 0);
        if (rv.getChildCount() > 1) dump(rv.getChildAt(1), "card");
    }

    static void dumpHeights(View v, int depth) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < depth; i++) sb.append("  ");
        System.out.println("  H" + depth + " " + v.getClass().getSimpleName()
            + " w=" + v.getWidth() + " h=" + v.getHeight());
        if (v instanceof ViewGroup && depth < 6) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dumpHeights(g.getChildAt(i), depth + 1);
        }
    }

    static void dump(View v, String path) {
        ViewGroup.LayoutParams lp = v.getLayoutParams();
        System.out.println("  DUMP " + path + " " + v.getClass().getSimpleName()
            + " w=" + v.getWidth() + " h=" + v.getHeight()
            + " lp=" + (lp == null ? "null" : lp.getClass().getSimpleName() + "(" + lp.width + "," + lp.height + ")"));
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) dump(g.getChildAt(i), path + "/" + i);
        }
    }

    @Test public void shot_list() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method sp = MainActivity.class.getDeclaredMethod("switchPage", int.class);
        sp.setAccessible(true); sp.invoke(a, 0);
        render(a, items(8, "设计文档-%d.pdf", "2026-01-01 10:00"), "1.5 GB");
        shoot(a, "/tmp/shot_list.png");
    }

    @Test public void shot_grid() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method sp = MainActivity.class.getDeclaredMethod("switchPage", int.class);
        sp.setAccessible(true); sp.invoke(a, 0);
        Field df = MainActivity.class.getDeclaredField("displayMode");
        df.setAccessible(true); df.set(a, 1);
        render(a, items(8, "照片-%d.jpg", "2026-01-02 11:00"), "1.5 GB");
        shoot(a, "/tmp/shot_grid.png");
    }

    @Test public void shot_imagepage() throws Exception {
        MainActivity a = Robolectric.buildActivity(MainActivity.class).setup().get();
        Method sp = MainActivity.class.getDeclaredMethod("switchPage", int.class);
        sp.setAccessible(true); sp.invoke(a, 1);
        render(a, items(7, "风景-%d.jpg", "2026-01-03 12:00"), "1.5 GB");
        shoot(a, "/tmp/shot_image.png");
    }
}
