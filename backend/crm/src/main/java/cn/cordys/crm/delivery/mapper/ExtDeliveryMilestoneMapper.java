package cn.cordys.crm.delivery.mapper;

import cn.cordys.crm.delivery.domain.DeliveryMilestone;
import org.apache.ibatis.annotations.Param;

/**
 * 交付里程碑自定义 SQL：按里程碑反查项目、行锁与提交命令条件更新。
 */
public interface ExtDeliveryMilestoneMapper {

    /**
     * 按组织与里程碑ID反查所属项目ID，用于提交命令在锁项目行前定位项目。
     *
     * @param id             里程碑ID
     * @param organizationId 组织ID
     * @return 项目ID；不存在或跨组织时为 null
     */
    String selectProjectId(@Param("id") String id, @Param("organizationId") String organizationId);

    /**
     * 按组织、项目与主键锁定里程碑行。调用方必须先锁定项目行，保持「项目行 → 里程碑」锁序。
     *
     * @param id             里程碑ID
     * @param organizationId 组织ID
     * @param projectId      项目ID
     * @return 里程碑行；不存在或不属于该项目时为 null
     */
    DeliveryMilestone selectForUpdate(@Param("id") String id, @Param("organizationId") String organizationId,
            @Param("projectId") String projectId);

    /**
     * 提交命令的条件更新：状态、当前版本、版本序号与锁版本同时匹配才成功，并写入当前版本ID与新的锁定版本。
     *
     * @param id                 里程碑ID
     * @param organizationId     组织ID
     * @param projectId          项目ID
     * @param revisionId         新版本ID
     * @param revisionNo         新版本序号
     * @param expectedVersion    期望的当前锁版本
     * @param expectedRevisionNo 期望的当前最高版本序号
     * @param userId             更新人
     * @param updateTime         更新时间（毫秒时间戳）
     * @return 影响行数，必须为 1 才视为成功
     */
    int submitRevision(@Param("id") String id, @Param("organizationId") String organizationId,
            @Param("projectId") String projectId, @Param("revisionId") String revisionId,
            @Param("revisionNo") int revisionNo, @Param("expectedVersion") int expectedVersion,
            @Param("expectedRevisionNo") int expectedRevisionNo, @Param("userId") String userId,
            @Param("updateTime") long updateTime);
}
