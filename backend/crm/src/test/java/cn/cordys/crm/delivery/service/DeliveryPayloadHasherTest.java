package cn.cordys.crm.delivery.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 载荷规范化与哈希单测：锁定字段顺序、空白/换行归一、文件清单排序去重与字段敏感度。
 */
class DeliveryPayloadHasherTest {

    @Test
    void submitHashMatchesKnownVector() {
        String hash = DeliveryPayloadHasher.submitHash("proj-1", "ms-1", 1, "首次提交",
                List.of("tmp-a", "tmp-b"));

        assertEquals("1beafbf702054acc5742eaced8a8bb3f612aac56d8a9b96aeb613157947610a7", hash);
    }

    @Test
    void submitCanonicalUsesFixedFieldOrderWithEmptyPlaceholders() {
        assertEquals("SUBMIT_REVISION\nproj-1\nms-1\n\n1\n\n首次提交\ntmp-a,tmp-b",
                DeliveryPayloadHasher.submitCanonical("proj-1", "ms-1", 1, "首次提交",
                        List.of("tmp-a", "tmp-b")));
    }

    @Test
    void summaryNormalizationTrimsWhitespaceAndUnifiesCrLf() {
        String normalized = DeliveryPayloadHasher.submitCanonical("proj-1", "ms-1", 1,
                "  第一行\r\n第二行  ", List.of("tmp-a"));
        String plain = DeliveryPayloadHasher.submitCanonical("proj-1", "ms-1", 1,
                "第一行\n第二行", List.of("tmp-a"));

        assertEquals(plain, normalized);
        assertEquals("SUBMIT_REVISION\nproj-1\nms-1\n\n1\n\n第一行\n第二行\ntmp-a", normalized);
    }

    @Test
    void tempFileIdsAreSortedDistinctAndCommaJoined() {
        List<String> reordered = List.of("tmp-b", "tmp-a", "tmp-b");
        String canonical = DeliveryPayloadHasher.submitCanonical("proj-1", "ms-1", 1, "说明",
                reordered);
        String expected = DeliveryPayloadHasher.submitCanonical("proj-1", "ms-1", 1, "说明",
                List.of("tmp-a", "tmp-b"));

        assertEquals(expected, canonical);
        assertTrue(canonical.endsWith("\ntmp-a,tmp-b"));
    }

    @ParameterizedTest(name = "[{index}] {0}")
    @CsvSource({
            "project, other-proj, ms-1, 1, 说明, tmp-a",
            "milestone, proj-1, other-ms, 1, 说明, tmp-a",
            "version, proj-1, ms-1, 2, 说明, tmp-a",
            "summary, proj-1, ms-1, 1, 其他说明, tmp-a",
            "file, proj-1, ms-1, 1, 说明, tmp-b",
            "fileCount, proj-1, ms-1, 1, 说明, 'tmp-a,tmp-b'"
    })
    void changingAnyPayloadFieldChangesHash(String label, String projectId, String milestoneId,
            Integer expectedVersion, String summary, String tempFileIds) {
        String baseline = DeliveryPayloadHasher.submitHash("proj-1", "ms-1", 1, "说明", List.of("tmp-a"));
        String changed = DeliveryPayloadHasher.submitHash(projectId, milestoneId, expectedVersion, summary,
                List.of(tempFileIds.split(",")));

        assertNotEquals(baseline, changed, label);
    }

    @Test
    void sha256HexIsLowercase64Hex() {
        String hash = DeliveryPayloadHasher.sha256Hex("abc");

        assertEquals(64, hash.length());
        assertTrue(hash.matches("^[0-9a-f]{64}$"));
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash);
    }

    @Test
    void sha256HexOfBytesMatchesStringOverload() {
        byte[] bytes = "%PDF-1.4 content".getBytes(java.nio.charset.StandardCharsets.UTF_8);
        String expected = DeliveryPayloadHasher.sha256Hex(new String(bytes, java.nio.charset.StandardCharsets.UTF_8));

        assertEquals(expected, DeliveryPayloadHasher.sha256Hex(bytes));
        assertEquals(64, DeliveryPayloadHasher.sha256Hex(new byte[0]).length());
    }

    @Test
    void blankOrNullTextsNormalizeToEmpty() {
        assertEquals("", DeliveryPayloadHasher.normalizeText(null));
        assertEquals("", DeliveryPayloadHasher.normalizeText("   "));
        assertEquals("", DeliveryPayloadHasher.joinTempFileIds(null));
        assertEquals("", DeliveryPayloadHasher.joinTempFileIds(List.of("  ")));
    }
}
