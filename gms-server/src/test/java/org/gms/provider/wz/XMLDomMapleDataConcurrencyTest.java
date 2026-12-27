package org.gms.provider.wz;

import org.gms.provider.Data;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XMLDomMapleDataConcurrencyTest {
    private static final int ITEMS = 24;

    private static Data fixture() {
        StringBuilder text = new StringBuilder("<imgdir name='Strings'><imgdir name='Consume'>\n");
        for (int i = 0; i < ITEMS; i++) {
            text.append("<imgdir name='").append(2000000 + i).append("'>\n")
                    .append("<string name='name' value='Potion ").append(i).append("'/>\n")
                    .append("<string name='desc' value='Restore ").append(i).append("'/>\n")
                    .append("</imgdir>\n");
        }
        byte[] bytes = text.append("</imgdir></imgdir>").toString().getBytes(StandardCharsets.UTF_8);
        return new XMLDomMapleData(new ByteArrayInputStream(bytes), Path.of("fixture", "strings"));
    }

    @Test
    void parallelReadersOfTheSameDocumentUseIndependentNodeWrappers() throws Exception {
        Data root = fixture();
        int workers = 8;
        var pool = Executors.newFixedThreadPool(workers, Thread.ofPlatform().daemon().factory());
        CountDownLatch ready = new CountDownLatch(workers);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int worker = 0; worker < workers; worker++) {
                // 模拟多个登录任务分别持有同一个 DOM 节点的包装对象。
                Data alias = worker % 2 == 0 ? root.getChildByPath("Consume") : root.iterator().next();
                int offset = worker;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    start.await();
                    for (int round = 0; round < 600; round++) {
                        int item = (round * 7 + offset * 5) % ITEMS;
                        String key = Integer.toString(2000000 + item);
                        Data child = alias.getChildByPath(key);
                        assertNotNull(child);
                        assertEquals(key, child.getName());
                        assertEquals("Consume", child.getParent().getName());
                        Data name = child.getChildByPath("name");
                        assertEquals(DataType.STRING, name.getType());
                        assertEquals("Potion " + item, name.getData());
                        assertEquals("Potion " + item, ((XMLDomMapleData) name).getAttributeValue("value"));
                        assertEquals("Restore " + item, child.getChildren().get(1).getData());
                        assertEquals(key, child.getChildByPath("../" + key).getName());
                    }
                    return null;
                }));
            }
            try {
                assertTrue(ready.await(10, TimeUnit.SECONDS));
            } finally {
                start.countDown();
            }
            for (Future<?> result : futures) {
                result.get(30, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }
    }
}
