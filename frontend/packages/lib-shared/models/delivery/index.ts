export type DeliveryProjectStatus = 'ACTIVE' | 'ARCHIVED';

export interface DeliveryProjectPageParams {
  customerId: string;
  keyword?: string;
  current?: number;
  pageSize?: number;
}

export interface DeliveryProjectListItem {
  id: string;
  name: string;
  ownerId: string;
  ownerName: string;
  status: DeliveryProjectStatus;
  milestoneTotal: number;
  acceptedCount: number;
  updateTime: number | string;
}

export interface DeliveryProjectAddParams {
  customerId: string;
  name: string;
}

export interface DeliveryProjectAddResponse {
  id: string;
  customerId: string;
  name: string;
  ownerId: string;
  status: DeliveryProjectStatus;
  lockVersion: number;
}
