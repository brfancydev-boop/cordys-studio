package cn.cordys.crm.delivery.mapper;

import cn.cordys.crm.delivery.domain.DeliveryProject;
import cn.cordys.crm.delivery.dto.response.DeliveryProjectListResponse;
import org.apache.ibatis.annotations.Param;

import java.util.List;

/**
 * 交付项目自定义 SQL：按客户分页（成员范围限定在 SQL 内）、行锁与条件更新锁版本。
 */
public interface ExtDeliveryProjectMapper {

    /**
     * 按客户分页查询当前用户可见的项目。可见范围仅包含负责人或项目成员，非成员在 SQL 层即被过滤。
     *
     * @param customerId     客户ID
     * @param keyword        项目名称关键字，可为空
     * @param organizationId 组织ID
     * @param userId         当前用户ID
     * @return 当前页项目列表（不含 ownerName，由服务层批量补齐）
     */
    List<DeliveryProjectListResponse> pageProjects(@Param("customerId") String customerId,
            @Param("keyword") String keyword, @Param("organizationId") String organizationId,
            @Param("userId") String userId);

    /**
     * 按组织与主键锁定项目行，用于成员替换、里程碑新增等写操作的锁序第一步。
     *
     * @param id             项目ID
     * @param organizationId 组织ID
     * @return 项目行；不存在或跨组织时为 null
     */
    DeliveryProject selectForUpdate(@Param("id") String id, @Param("organizationId") String organizationId);

    /**
     * 条件递增项目锁版本。仅当项目仍为 ACTIVE 且锁版本等于期望值时成功。
     *
     * @param id              项目ID
     * @param organizationId  组织ID
     * @param expectedVersion 期望的当前锁版本
     * @param userId          更新人
     * @param updateTime      更新时间（毫秒时间戳）
     * @return 影响行数，必须为 1 才视为成功
     */
    int increaseLockVersion(@Param("id") String id, @Param("organizationId") String organizationId,
            @Param("expectedVersion") Integer expectedVersion, @Param("userId") String userId,
            @Param("updateTime") long updateTime);
}
