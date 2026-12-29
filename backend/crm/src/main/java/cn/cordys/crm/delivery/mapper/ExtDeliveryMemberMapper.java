package cn.cordys.crm.delivery.mapper;

import org.apache.ibatis.annotations.Param;

/**
 * 交付成员自定义 SQL。
 */
public interface ExtDeliveryMemberMapper {

    /**
     * 统计用户在项目中的成员行数，用于判断可见性与写权限。
     *
     * @param organizationId 组织ID
     * @param projectId      项目ID
     * @param userId         用户ID
     * @return 成员行数（0 或 1）
     */
    int countMember(@Param("organizationId") String organizationId, @Param("projectId") String projectId,
            @Param("userId") String userId);

    /**
     * 查询用户在指定项目中的成员角色。
     *
     * @param organizationId 组织ID
     * @param projectId      项目ID
     * @param userId         用户ID
     * @return 成员角色（DELIVERER/REVIEWER）；非成员时为 null
     */
    String selectRole(@Param("organizationId") String organizationId, @Param("projectId") String projectId,
            @Param("userId") String userId);

    /**
     * 删除项目下的全部成员行。调用方必须已锁定项目行并在同一事务内插入新清单。
     *
     * @param organizationId 组织ID
     * @param projectId      项目ID
     * @return 删除行数
     */
    int deleteByProject(@Param("organizationId") String organizationId, @Param("projectId") String projectId);
}
