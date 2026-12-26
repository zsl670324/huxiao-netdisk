package cc.huxiao.netdisk;

import org.junit.Test;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class ParseTest {

    static String res(String name) throws Exception {
        try (InputStream in = ParseTest.class.getResourceAsStream("/" + name)) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) > 0) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        }
    }

    @Test
    public void parsesRealServerTable() throws Exception {
        // 按仓库服务端 index.php 的真实标记构造的夹具
        List<MainActivity.Item> items = MainActivity.parseFileList(res("server_fixture.html"));
        assertEquals(3, items.size());
        assertEquals("huxiao-netdisk-v3.4.apk", items.get(0).name);
        assertEquals("8.1 MB", items.get(0).sizeStr);
        assertEquals("2026-12-26 20:31", items.get(0).timeStr);
        assertTrue(items.get(0).shared); // 带 取消分享 按钮
        assertEquals("设计文档 原型.zip", items.get(1).name); // URL 解码
        assertEquals("backup.tar.gz", items.get(2).name);
    }

    @Test
    public void tempUploadPage_yieldsZeroFiles() throws Exception {
        // 服务端根路径现在的「临时上传」页：不含文件表格、不含密码页标记
        String html = res("real_root.html");
        assertTrue(html.contains("临时上传"));
        assertEquals(0, MainActivity.parseFileList(html).size());
        assertTrue(!html.contains("私有网盘，请输入密码"));
    }
}
