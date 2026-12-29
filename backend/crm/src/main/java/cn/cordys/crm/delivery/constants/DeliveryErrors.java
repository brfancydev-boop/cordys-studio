package cn.cordys.crm.delivery.constants;

import cn.cordys.common.exception.GenericException;
import cn.cordys.common.response.result.CrmHttpResultCode;
import cn.cordys.common.util.Translator;

/**
 * 交付模块错误构造入口，统一 HTTP 语义与国际化键，避免各服务散落业务码。
 */
public final class DeliveryErrors {

    private DeliveryErrors() {
    }

    /**
     * 参数错误：返回 400 与指定国际化文案。
     *
     * @param messageKey 国际化消息键
     * @return 总异常
     */
    public static GenericException invalidParam(String messageKey) {
        return new GenericException(CrmHttpResultCode.VALIDATE_FAILED, Translator.get(messageKey));
    }

    /**
     * 资源不可见：非成员、跨组织、客户不可读或资源不存在统一返回相同文案，不泄漏存在性。
     *
     * @return 总异常
     */
    public static GenericException resourceInvisible() {
        return new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.resource.invisible"));
    }

    /**
     * 动作不允许：调用者可见项目，但当前角色或状态不允许该操作。
     *
     * @return 总异常
     */
    public static GenericException actionForbidden() {
        return new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.action.forbidden"));
    }

    /**
     * 自验禁止：验收人同时是该版本提交人时返回 403 专用文案。
     *
     * @return 总异常
     */
    public static GenericException selfReviewForbidden() {
        return new GenericException(CrmHttpResultCode.FORBIDDEN, Translator.get("delivery.self_review.forbidden"));
    }

    /**
     * 状态或版本冲突：返回 409 与指定国际化文案。
     *
     * @param messageKey 国际化消息键
     * @return 总异常
     */
    public static GenericException conflict(String messageKey) {
        return new GenericException(CrmHttpResultCode.CONFLICT, Translator.get(messageKey));
    }

    /**
     * 请求号复用：同一操作者、同一命令与请求号携带了不同载荷，返回 409/101409。
     *
     * @return 总异常
     */
    public static GenericException requestConflict() {
        return new GenericException(CrmHttpResultCode.REQUEST_CONFLICT, Translator.get("delivery.request.reused"));
    }

    /**
     * 可见项目下的子资源不存在，返回 404 专用文案，便于前端刷新详情。
     *
     * @return 总异常
     */
    public static GenericException notFound() {
        return new GenericException(CrmHttpResultCode.NOT_FOUND, Translator.get("delivery.not_found"));
    }
}
