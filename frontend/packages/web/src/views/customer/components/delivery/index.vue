<template>
  <CrmCard hide-footer no-content-bottom-padding class="h-full">
    <div v-if="loadError" class="flex h-full flex-col items-center justify-center gap-[12px]">
      <span class="text-[14px] text-[var(--text-n4)]">{{ t('delivery.project.loadFailed') }}</span>
      <n-button secondary size="small" @click="fetchProjects">{{ t('common.retry') }}</n-button>
    </div>
    <CrmTable
      v-else
      v-bind="propsRes"
      class="crm-delivery-table"
      @page-change="propsEvent.pageChange"
      @page-size-change="propsEvent.pageSizeChange"
      @sorter-change="propsEvent.sorterChange"
      @filter-change="propsEvent.filterChange"
      @refresh="fetchProjects"
    >
      <template #tableTop>
        <div class="text-[14px] font-medium text-[var(--text-n1)]">
          {{ t('delivery.project.total', { count: propsRes.crmPagination?.itemCount || 0 }) }}
        </div>
      </template>
      <template #actionRight>
        <n-button v-if="canCreate" type="primary" @click="openCreateModal">
          {{ t('delivery.project.create') }}
        </n-button>
      </template>
      <template #empty>
        <div class="flex w-full items-center justify-center">
          <span class="text-[14px] text-[var(--text-n4)]">{{ t('delivery.project.empty') }}</span>
        </div>
      </template>
    </CrmTable>
  </CrmCard>
  <CrmModal
    v-model:show="createModalVisible"
    :title="t('delivery.project.createTitle')"
    :positive-text="t('common.create')"
    :ok-loading="createLoading"
    @cancel="resetCreateForm"
    @confirm="handleCreate"
  >
    <n-form ref="formRef" :model="createForm" :rules="rules" label-placement="top" require-mark-placement="right">
      <n-form-item path="name" :label="t('delivery.project.name')">
        <n-input
          v-model:value="createForm.name"
          :maxlength="NAME_MAX_LENGTH"
          clearable
          show-count
          :placeholder="t('delivery.project.namePlaceholder')"
          @keydown.enter.prevent="handleCreate"
        />
      </n-form-item>
    </n-form>
  </CrmModal>
</template>

<script setup lang="ts">
  import { computed, h, onMounted, reactive, ref } from 'vue';
  import { FormInst, FormItemRule, FormRules, NButton, NForm, NFormItem, NInput, useMessage } from 'naive-ui';

  import { useI18n } from '@lib/shared/hooks/useI18n';
  import type { TableQueryParams } from '@lib/shared/models/common';
  import type { DeliveryProjectStatus } from '@lib/shared/models/delivery';

  import CrmCard from '@/components/pure/crm-card/index.vue';
  import CrmModal from '@/components/pure/crm-modal/index.vue';
  import CrmTable from '@/components/pure/crm-table/index.vue';
  import type { CrmDataTableColumn } from '@/components/pure/crm-table/type';
  import useTable from '@/components/pure/crm-table/useTable';
  import CrmTag from '@/components/pure/crm-tag/index.vue';

  import { addDeliveryProject, getDeliveryProjectPage } from '@/api/modules';
  import { hasAnyPermission } from '@/utils/permission';

  defineOptions({
    name: 'CustomerDeliveryTab',
  });

  const props = defineProps<{
    sourceId: string;
    readonly?: boolean;
  }>();

  const { t } = useI18n();
  const Message = useMessage();

  const NAME_MAX_LENGTH = 100;

  const statusLabelKeyMap: Record<DeliveryProjectStatus, string> = {
    ACTIVE: 'delivery.project.status.active',
    ARCHIVED: 'delivery.project.status.archived',
  };

  const columns: CrmDataTableColumn[] = [
    {
      title: t('delivery.project.name'),
      key: 'name',
      width: 220,
      ellipsis: {
        tooltip: true,
      },
    },
    {
      title: t('delivery.project.owner'),
      key: 'ownerName',
      width: 120,
      ellipsis: {
        tooltip: true,
      },
    },
    {
      title: t('delivery.project.milestoneProgress'),
      key: 'milestoneProgress',
      width: 160,
      render: (row) => `${row.acceptedCount ?? 0} / ${row.milestoneTotal ?? 0}`,
    },
    {
      title: t('delivery.project.status'),
      key: 'status',
      width: 96,
      render: (row) => {
        const status = row.status as DeliveryProjectStatus;
        return h(
          CrmTag,
          {
            size: 'small',
            theme: 'light',
            type: status === 'ACTIVE' ? 'success' : 'default',
          },
          {
            default: () => (statusLabelKeyMap[status] ? t(statusLabelKeyMap[status]) : status),
          }
        );
      },
    },
    {
      title: t('common.updateTime'),
      key: 'updateTime',
      width: 160,
      ellipsis: {
        tooltip: true,
      },
    },
  ];

  async function loadProjectList(params: TableQueryParams) {
    return getDeliveryProjectPage({
      customerId: props.sourceId,
      keyword: params.keyword || undefined,
      current: params.current || 1,
      pageSize: params.pageSize || 10,
    });
  }

  const { propsRes, propsEvent, loadList } = useTable(loadProjectList, {
    columns,
    containerClass: '.crm-delivery-table',
  });

  const loadError = ref(false);

  async function fetchProjects() {
    loadError.value = false;
    try {
      await loadList();
    } catch {
      // 请求层已统一提示；页面保留重试入口
      loadError.value = true;
    }
  }

  const canCreate = computed(() => !props.readonly && hasAnyPermission(['DELIVERY:ADD']));

  const createModalVisible = ref(false);
  const createLoading = ref(false);
  const formRef = ref<FormInst | null>(null);
  const createForm = reactive({
    name: '',
  });

  const rules: FormRules = {
    name: [
      {
        trigger: ['input', 'blur'],
        validator: (_rule: FormItemRule, value: string) => {
          const name = (value || '').trim();
          if (!name) {
            return new Error(t('delivery.project.nameRequired'));
          }
          if (name.length > NAME_MAX_LENGTH) {
            return new Error(t('delivery.project.nameTooLong'));
          }
          return true;
        },
      },
    ],
  };

  function resetCreateForm() {
    createForm.name = '';
    formRef.value?.restoreValidation();
  }

  function openCreateModal() {
    resetCreateForm();
    createModalVisible.value = true;
  }

  async function handleCreate() {
    if (createLoading.value || !formRef.value) {
      return;
    }
    try {
      await formRef.value.validate();
    } catch {
      return;
    }
    createLoading.value = true;
    try {
      await addDeliveryProject({
        customerId: props.sourceId,
        name: createForm.name.trim(),
      });
      Message.success(t('delivery.project.createSuccess'));
      createModalVisible.value = false;
      createForm.name = '';
      // 创建成功后回到第一页，重新从数据库读取项目列表
      if (propsRes.value.crmPagination) {
        propsRes.value.crmPagination.page = 1;
      }
      await fetchProjects();
    } catch {
      // 错误详情（messageDetail）由请求层统一展示，保留弹窗供修改后重试
    } finally {
      createLoading.value = false;
    }
  }

  onMounted(() => {
    fetchProjects();
  });

  watch(
    () => props.sourceId,
    () => {
      // 切换客户时先清空旧数据，再由父组件通过 key 重建当前实例并重新查询
      propsRes.value.data = [];
      if (propsRes.value.crmPagination) {
        propsRes.value.crmPagination.page = 1;
        propsRes.value.crmPagination.itemCount = 0;
      }
      fetchProjects();
    }
  );
</script>
