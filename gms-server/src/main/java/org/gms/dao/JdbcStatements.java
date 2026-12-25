package org.gms.dao;

import org.apache.ibatis.builder.xml.XMLMapperEntityResolver;
import org.apache.ibatis.parsing.XPathParser;

import java.io.IOException;
import java.util.HashMap;
import java.util.Map;

/**
 * 旧 JDBC 游标、批处理及程序启动阶段使用的静态 MyBatis SQL 片段。
 * 保留语句原始空白和问号位置。按类缓存只读文本，拒绝运行时标识符插值。
 */
public final class JdbcStatements {
    private JdbcStatements() {}

    private static final ClassValue<Map<String,String>> FRAGMENTS = new ClassValue<>() {
        @Override protected Map<String,String> computeValue(Class<?> owner) {
            String namespace = "org.gms.dao.jdbc." + owner.getSimpleName();
            String file = "/" + namespace.replace('.', '/') + ".xml";
            try (var stream = owner.getResourceAsStream(file)) {
                if (stream == null) throw new IllegalStateException(file);
                var parser = new XPathParser(stream, true, null, new XMLMapperEntityResolver());
                var root = parser.evalNode("/mapper");
                if (!namespace.equals(root.getStringAttribute("namespace"))) throw new IllegalStateException(file);
                var values = new HashMap<String,String>();
                for (var node : root.getChildren()) {
                    String id = node.getStringAttribute("id");
                    String sql = node.getNode().getTextContent();
                    if (!"sql".equals(node.getName()) || id == null || id.isBlank() || sql == null || sql.isBlank()
                            || !node.getChildren().isEmpty() || sql.contains("${") || sql.contains("#{")
                            || values.putIfAbsent(id, sql) != null) {
                        throw new IllegalStateException(namespace + "." + id);
                    }
                }
                return Map.copyOf(values);
            } catch (IOException ex) {
                throw new IllegalStateException(file, ex);
            }
        }
    };

    public static String sql(Class<?> owner, String id) {
        String text = FRAGMENTS.get(owner).get(id);
        if (text == null) throw new IllegalArgumentException(owner.getName() + "." + id);
        return text;
    }
}
