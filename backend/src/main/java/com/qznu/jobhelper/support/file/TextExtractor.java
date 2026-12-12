package com.qznu.jobhelper.support.file;

import com.qznu.jobhelper.common.exception.BizException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.springframework.stereotype.Component;

import javax.xml.stream.XMLInputFactory;
import javax.xml.stream.XMLStreamConstants;
import javax.xml.stream.XMLStreamReader;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * PDF/DOCX/TXT 文本抽取。
 */
@Component
public class TextExtractor {

    private static final Pattern WORD_EXTRA_PART = Pattern.compile(
            "word/(?:header|footer)\\d*\\.xml|word/(?:footnotes|endnotes)\\.xml");

    /**
     * 按扩展名选择 PDF、DOCX 或 TXT 抽取器，统一返回去噪后的纯文本。
     */
    public String extract(Path file, String extension) {
        try {
            return switch (extension.toLowerCase()) {
                case "pdf" -> extractPdf(file);
                case "docx" -> extractDocx(file);
                case "txt" -> normalize(Files.readString(file, StandardCharsets.UTF_8));
                default -> throw BizException.badRequest("不支持的简历格式");
            };
        } catch (BizException exception) {
            throw exception;
        } catch (Exception exception) {
            throw BizException.badRequest("简历文件无法解析，请检查文件是否损坏");
        }
    }

    /** 使用 PDFBox 提取 PDF 文本，并拒绝加密文档。 */
    private String extractPdf(Path file) throws Exception {
        try (PDDocument document = Loader.loadPDF(file.toFile())) {
            if (document.isEncrypted()) {
                throw BizException.badRequest("暂不支持加密 PDF");
            }
            return normalize(new PDFTextStripper().getText(document));
        }
    }

    /**
     * DOCX 优先扫描 XML 文本节点，能覆盖文本框内容；XML 为空时才用 POI 兜底。
     */
    private String extractDocx(Path file) throws Exception {
        /*
         * XWPFWordExtractor 只读取正文段落时会漏掉文本框中的简历内容。
         * 这里直接扫描 Word XML 里的 w:t 节点，同时跳过 mc:Fallback，
         * 避免同一段文本框在 Choice/Fallback 中被重复抽取。
         */
        String xmlText = extractWordXml(file);
        if (!xmlText.isBlank()) {
            return normalize(xmlText);
        }

        // 极少数非标准 DOCX 仍用 POI 兜底，保证兼容性。
        try (InputStream input = Files.newInputStream(file);
             XWPFDocument document = new XWPFDocument(input);
             XWPFWordExtractor extractor = new XWPFWordExtractor(document)) {
            return normalize(extractor.getText());
        }
    }

    /**
     * 读取 document.xml、页眉页脚和脚注等 Word 部件。
     * 关闭 DTD 与外部实体，避免处理不可信文件时发生 XXE。
     */
    private String extractWordXml(Path file) throws Exception {
        XMLInputFactory factory = XMLInputFactory.newFactory();
        factory.setProperty(XMLInputFactory.SUPPORT_DTD, false);
        factory.setProperty(XMLInputFactory.IS_SUPPORTING_EXTERNAL_ENTITIES, false);
        factory.setProperty(XMLInputFactory.IS_COALESCING, true);

        try (ZipFile zip = new ZipFile(file.toFile())) {
            List<String> partNames = new ArrayList<>();
            partNames.add("word/document.xml");
            zip.stream()
                    .map(ZipEntry::getName)
                    .filter(name -> WORD_EXTRA_PART.matcher(name).matches())
                    .sorted()
                    .forEach(partNames::add);

            StringBuilder text = new StringBuilder();
            for (String partName : partNames) {
                ZipEntry entry = zip.getEntry(partName);
                if (entry == null) {
                    continue;
                }
                try (InputStream input = zip.getInputStream(entry)) {
                    appendWordXmlText(factory, input, text);
                }
                text.append('\n');
            }
            return text.toString();
        }
    }

    /**
     * 只读取可见文本节点。段落、表格单元格在结束标签处补换行或空格，
     * 这样后续按段落拆分能力条目时不会把所有经历粘成一行。
     */
    private void appendWordXmlText(XMLInputFactory factory, InputStream input,
                                   StringBuilder text) throws Exception {
        XMLStreamReader reader = factory.createXMLStreamReader(input);
        try {
            while (reader.hasNext()) {
                int event = reader.next();
                if (event == XMLStreamConstants.START_ELEMENT) {
                    String localName = reader.getLocalName();
                    if ("Fallback".equals(localName)) {
                        skipElement(reader);
                        continue;
                    }
                    switch (localName) {
                        case "t" -> text.append(reader.getElementText());
                        case "tab" -> text.append('\t');
                        case "br", "cr" -> text.append('\n');
                        default -> {
                        }
                    }
                } else if (event == XMLStreamConstants.END_ELEMENT) {
                    switch (reader.getLocalName()) {
                        case "p" -> text.append('\n');
                        case "tc" -> text.append('\t');
                        case "tr" -> text.append('\n');
                        default -> {
                        }
                    }
                }
            }
        } finally {
            reader.close();
        }
    }

    private void skipElement(XMLStreamReader reader) throws Exception {
        int depth = 1;
        while (depth > 0 && reader.hasNext()) {
            int event = reader.next();
            if (event == XMLStreamConstants.START_ELEMENT) {
                depth++;
            } else if (event == XMLStreamConstants.END_ELEMENT) {
                depth--;
            }
        }
    }

    /** 统一换行、压缩连续空白，便于后续按段落和能力类型切分。 */
    private String normalize(String text) {
        if (text == null) {
            return "";
        }
        return text.replace("\u0000", "")
                .replace("\r\n", "\n")
                .replace('\r', '\n')
                .replaceAll("[\\t ]+", " ")
                .replaceAll("\\n{3,}", "\n\n")
                .trim();
    }
}
