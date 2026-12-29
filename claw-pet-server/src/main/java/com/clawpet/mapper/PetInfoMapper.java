package com.clawpet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.clawpet.entity.PetInfo;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

public interface PetInfoMapper extends BaseMapper<PetInfo> {

    /** 仅当宠物当前状态等于 fromStatus 时才更新为 toStatus，返回影响行数 */
    @Update("UPDATE pet_info SET status = #{toStatus}, updated_at = NOW() "
            + "WHERE id = #{id} AND status = #{fromStatus} AND deleted = 0")
    int updateStatusIfCurrent(@Param("id") Long id,
                              @Param("fromStatus") String fromStatus,
                              @Param("toStatus") String toStatus);

    /** 原子递增浏览量，避免并发读改写丢失计数 */
    @Update("UPDATE pet_info SET view_count = view_count + 1 WHERE id = #{id} AND deleted = 0")
    int incrementViewCount(@Param("id") Long id);
}
