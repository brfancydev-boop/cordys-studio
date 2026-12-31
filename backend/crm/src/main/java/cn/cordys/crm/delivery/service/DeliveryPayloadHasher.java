package cn.cordys.crm.delivery.service;

import cn.cordys.crm.delivery.constants.DeliveryReceiptCommand;
import org.apache.commons.lang3.StringUtils;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 交付命令载荷规范化与哈希。
 * <p>
 * 按固定顺序拼接 command、projectId、milestoneId、revisionId、expectedVersion、result、规范化文本与
 * 排序去重后的 tempFileIds，再做 SHA-256，得到写入 {@code delivery_receipt.payload_hash} 的 64 位小写十六进制串。
 * 提交命令的规范化文本取提交说明（summary），验收命令取决定原因（reason）；二者在各自命令内同处固定位置。
 * 任一字段变化都会产生不同哈希，用于判断「同键同载荷回放」或「同键异载荷 409」。
 */
public final class DeliveryPayloadHasher {

    private static final String FIELD_SEPARATOR = "\n";

    private DeliveryPayloadHasher() {
    }

    /**
     * 计算提交版本命令的规范化载荷哈希。
     *
     * @param projectId       里程碑所属项目ID
     * @param milestoneId     里程碑ID
     * @param expectedVersion 请求携带的里程碑锁版本
     * @param summary         提交说明
     * @param tempFileIds     本次临时文件ID清单
     * @return 64 位小写十六进制 SHA-256
     */
    public static String submitHash(String projectId, String milestoneId, Integer expectedVersion, String summary,
            List<String> tempFileIds) {
        return sha256Hex(submitCanonical(projectId, milestoneId, expectedVersion, summary, tempFileIds));
    }

    /**
     * 构造提交版本命令的规范化载荷原文，字段顺序固定，便于单测直接断言。
     *
     * @param projectId       里程碑所属项目ID
     * @param milestoneId     里程碑ID
     * @param expectedVersion 请求携带的里程碑锁版本
     * @param summary         提交说明
     * @param tempFileIds     本次临时文件ID清单
     * @return 规范化载荷原文
     */
    public static String submitCanonical(String projectId, String milestoneId, Integer expectedVersion,
            String summary, List<String> tempFileIds) {
        return canonical(DeliveryReceiptCommand.SUBMIT_REVISION.name(), projectId, milestoneId, null,
                expectedVersion, null, summary, tempFileIds);
    }

    static String canonical(String command, String projectId, String milestoneId, String revisionId,
            Integer expectedVersion, String result, String normalizedText, List<String> tempFileIds) {
        return String.join(FIELD_SEPARATOR,
                StringUtils.defaultString(command),
                StringUtils.defaultString(projectId),
                StringUtils.defaultString(milestoneId),
                StringUtils.defaultString(revisionId),
                expectedVersion == null ? "" : String.valueOf(expectedVersion),
                StringUtils.defaultString(result),
                normalizeText(normalizedText),
                joinTempFileIds(tempFileIds));
    }

    /**
     * 规范化文本：去首尾空白（含首尾换行），并将 {@code \r\n} 归一为 {@code \n}。
     *
     * @param text 原始文本
     * @return 规范化后的文本，null 视为空串
     */
    static String normalizeText(String text) {
        if (text == null) {
            return "";
        }
        return text.trim().replace("\r\n", "\n");
    }

    /**
     * 临时文件ID清单的规范化形式：去空白、去空值、去重后按字典序升序，以逗号连接。
     *
     * @param tempFileIds 临时文件ID清单
     * @return 逗号连接的规范化文件清单
     */
    static String joinTempFileIds(List<String> tempFileIds) {
        if (tempFileIds == null || tempFileIds.isEmpty()) {
            return "";
        }
        return tempFileIds.stream()
                .filter(Objects::nonNull)
                .map(StringUtils::trimToEmpty)
                .filter(id -> !id.isEmpty())
                .distinct()
                .sorted()
                .collect(Collectors.joining(","));
    }

    /**
     * 计算字符串 UTF-8 字节的 SHA-256，返回 64 位小写十六进制。
     *
     * @param value 原文
     * @return SHA-256 十六进制串
     */
    public static String sha256Hex(String value) {
        return sha256Hex(value.getBytes(StandardCharsets.UTF_8));
    }

    /**
     * 计算字节数组的 SHA-256，返回 64 位小写十六进制。
     *
     * @param bytes 字节内容
     * @return SHA-256 十六进制串
     */
    public static String sha256Hex(byte[] bytes) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
