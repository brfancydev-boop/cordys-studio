package cn.cordys.crm.delivery.constants;

/**
 * 需要请求回执的交付命令（{@code delivery_receipt.command}）。只有提交与验收支持同请求重放。
 */
public enum DeliveryReceiptCommand {
    /**
     * 提交版本
     */
    SUBMIT_REVISION,
    /**
     * 验收决定
     */
    ADD_DECISION
}
