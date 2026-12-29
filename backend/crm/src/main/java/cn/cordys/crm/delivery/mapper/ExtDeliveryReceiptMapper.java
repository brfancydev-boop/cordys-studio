package cn.cordys.crm.delivery.mapper;

import cn.cordys.crm.delivery.domain.DeliveryReceipt;
import org.apache.ibatis.annotations.Param;

/**
 * 交付请求回执自定义 SQL：按唯一键查询已存在的回执。
 */
public interface ExtDeliveryReceiptMapper {

    /**
     * 按组织、操作人、命令与请求号查询回执。
     *
     * @param organizationId 组织ID
     * @param actorId        操作人ID
     * @param command        命令（SUBMIT_REVISION/ADD_DECISION）
     * @param requestId      客户端请求号
     * @return 已存在的回执；不存在时为 null
     */
    DeliveryReceipt selectByRequest(@Param("organizationId") String organizationId, @Param("actorId") String actorId,
            @Param("command") String command, @Param("requestId") String requestId);
}
