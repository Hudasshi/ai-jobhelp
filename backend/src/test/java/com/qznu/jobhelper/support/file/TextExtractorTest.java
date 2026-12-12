package com.qznu.jobhelper.support.file;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 简历文本抽取回归测试。Word 简历常把正文放在文本框、表格和
 * AlternateContent 中，普通段落提取会漏掉这些内容。
 */
class TextExtractorTest {

    private final TextExtractor extractor = new TextExtractor();

    @TempDir
    Path tempDir;

    @Test
    void docxReadsTextFromParagraphsTablesAndTextBoxes() throws Exception {
        Path docx = tempDir.resolve("resume.docx");
        String documentXml = """
                <?xml version="1.0" encoding="UTF-8" standalone="yes"?>
                <w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"
                            xmlns:mc="http://schemas.openxmlformats.org/markup-compatibility/2006">
                  <w:body>
                    <w:p><w:r><w:t>教育背景</w:t></w:r></w:p>
                    <w:tbl>
                      <w:tr>
                        <w:tc><w:p><w:r><w:t>项目经历</w:t></w:r></w:p></w:tc>
                        <w:tc><w:p><w:r><w:t>负责 Spring Boot 后端开发</w:t></w:r></w:p></w:tc>
                      </w:tr>
                    </w:tbl>
                    <w:p>
                      <w:r>
                        <mc:AlternateContent>
                          <mc:Choice Requires="wps">
                            <w:txbxContent>
                              <w:p><w:r><w:t>联系电话 13800000000</w:t></w:r></w:p>
                            </w:txbxContent>
                          </mc:Choice>
                          <mc:Fallback>
                            <w:txbxContent>
                              <w:p><w:r><w:t>联系电话 13800000000</w:t></w:r></w:p>
                            </w:txbxContent>
                          </mc:Fallback>
                        </mc:AlternateContent>
                      </w:r>
                    </w:p>
                  </w:body>
                </w:document>
                """;
        writeDocx(docx, documentXml);

        String text = extractor.extract(docx, "docx");

        assertThat(text).contains("教育背景", "项目经历", "Spring Boot", "13800000000");
        assertThat(countOccurrences(text, "13800000000")).isEqualTo(1);
    }

    @Test
    void txtIsReadAsUtf8AndNormalized() throws Exception {
        Path txt = tempDir.resolve("resume.txt");
        Files.writeString(txt, "姓名：张三\r\n\r\n\r\n技能：Java\tSpring Boot",
                StandardCharsets.UTF_8);

        String text = extractor.extract(txt, "txt");

        assertThat(text).isEqualTo("姓名：张三\n\n技能：Java Spring Boot");
    }

    private void writeDocx(Path path, String documentXml) throws Exception {
        try (OutputStream output = Files.newOutputStream(path);
             ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            zip.putNextEntry(new ZipEntry("word/document.xml"));
            zip.write(documentXml.getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
        }
    }

    private int countOccurrences(String text, String target) {
        int count = 0;
        int index = 0;
        while ((index = text.indexOf(target, index)) >= 0) {
            count++;
            index += target.length();
        }
        return count;
    }
}
