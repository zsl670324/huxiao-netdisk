package cc.huxiao.netdisk;

import android.view.View;
import android.view.ViewGroup;

import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.android.controller.ActivityController;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class LayoutTest {

    static RecyclerView recyclerOf(MainActivity a) throws Exception {
        Field f = MainActivity.class.getDeclaredField("listView");
        f.setAccessible(true);
        return (RecyclerView) f.get(a);
    }

    @SuppressWarnings("unchecked")
    static void render(MainActivity a, List items, String used) throws Exception {
        Method m = MainActivity.class.getDeclaredMethod("render", List.class, String.class);
        m.setAccessible(true);
        m.invoke(a, items, used);
    }

    static List<MainActivity.Item> fakeItems(int n, String timeStr) {
        List<MainActivity.Item> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            MainActivity.Item it = new MainActivity.Item();
            it.name = "文件" + i + ".zip";
            it.sizeStr = "1.2 KB";
            it.timeStr = timeStr;
            out.add(it);
        }
        return out;
    }

    @Test
    public void listMode_cardHeightsWrap() throws Exception {
        ActivityController<MainActivity> ac = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ac.get();
        render(a, fakeItems(10, "2026-01-01 10:00"), "1.5 GB");
        RecyclerView rv = recyclerOf(a);
        int w = 1080, h = 2280;
        rv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                   View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        rv.layout(0, 0, w, h);
        System.out.println("LIST mode child heights:");
        for (int i = 0; i < rv.getChildCount(); i++) {
            View c = rv.getChildAt(i);
            System.out.println("  child" + i + " h=" + c.getHeight() + " lpH=" + c.getLayoutParams().height
                + " measured=" + c.getMeasuredHeight());
        }
        // 断言：每张卡片高度应远小于整屏（比如 < 300px @mdpi? 这里 density=1，72dp≈72px）
        for (int i = 0; i < rv.getChildCount(); i++) {
            if (rv.getChildAt(i).getMeasuredHeight() > 400)
                throw new AssertionError("card " + i + " stretched: " + rv.getChildAt(i).getMeasuredHeight());
        }
    }

    @Test
    public void gridMode_childHeights() throws Exception {
        ActivityController<MainActivity> ac = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ac.get();
        a.runOnUiThread(() -> a.switchPage(0));
        Field f = MainActivity.class.getDeclaredField("displayMode");
        f.setAccessible(true);
        f.set(a, 1); // 网格模式
        render(a, fakeItems(8, "2026-01-01 10:00"), "1.5 GB");
        RecyclerView rv = recyclerOf(a);
        int w = 1080, h = 2280;
        rv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                   View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        rv.layout(0, 0, w, h);
        System.out.println("GRID mode: lm=" + rv.getLayoutManager().getClass().getSimpleName()
            + " childCount=" + rv.getChildCount());
        for (int i = 0; i < rv.getChildCount(); i++) {
            View c = rv.getChildAt(i);
            System.out.println("  child" + i + " h=" + c.getHeight() + " w=" + c.getWidth());
        }
    }

    @Test
    public void imagePage_withDateHeaders() throws Exception {
        ActivityController<MainActivity> ac = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ac.get();
        a.runOnUiThread(() -> a.switchPage(1)); // 图片页
        render(a, fakeItems(6, "2026-01-01 10:00"), "1.5 GB");
        RecyclerView rv = recyclerOf(a);
        int w = 1080, h = 2280;
        rv.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                   View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY));
        rv.layout(0, 0, w, h);
        System.out.println("IMAGE page: lm=" + rv.getLayoutManager().getClass().getSimpleName()
            + " childCount=" + rv.getChildCount());
        for (int i = 0; i < rv.getChildCount(); i++) {
            View c = rv.getChildAt(i);
            System.out.println("  child" + i + " " + c.getClass().getSimpleName()
                + " h=" + c.getHeight() + " w=" + c.getWidth()
                + " text=" + (c instanceof android.widget.TextView ? ((android.widget.TextView) c).getText() : ""));
        }
    }
}
