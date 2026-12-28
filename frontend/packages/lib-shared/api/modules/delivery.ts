import type { CordysAxios } from '@lib/shared/api/http/Axios';
import { AddDeliveryProjectUrl, GetDeliveryProjectPageUrl } from '@lib/shared/api/requrls/delivery';
import type { CommonList } from '@lib/shared/models/common';
import type {
  DeliveryProjectAddParams,
  DeliveryProjectAddResponse,
  DeliveryProjectListItem,
  DeliveryProjectPageParams,
} from '@lib/shared/models/delivery';

export default function useDeliveryApi(CDR: CordysAxios) {
  // 按客户查询当前用户可见的交付项目
  function getDeliveryProjectPage(data: DeliveryProjectPageParams) {
    return CDR.post<CommonList<DeliveryProjectListItem>>({ url: GetDeliveryProjectPageUrl, data });
  }

  // 创建交付项目（负责人固定为当前会话用户）
  function addDeliveryProject(data: DeliveryProjectAddParams) {
    return CDR.post<DeliveryProjectAddResponse>({ url: AddDeliveryProjectUrl, data });
  }

  return {
    getDeliveryProjectPage,
    addDeliveryProject,
  };
}
