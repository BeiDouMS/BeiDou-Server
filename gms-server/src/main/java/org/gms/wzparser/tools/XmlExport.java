package org.gms.wzparser.tools;

import org.gms.wzparser.WzImage;

import java.nio.file.Path;

/**
 * 最小占位类：仅满足 WzImage.exportToXml 的编译期依赖。
 * img 图标提取不使用 XML 导出（那属于 WZ→XML 工具链）。
 */
public class XmlExport {
    public XmlExport(WzImage image, int indent, boolean linux, MediaExportType meType) {
    }

    public boolean export(Path path) {
        return false;
    }
}
