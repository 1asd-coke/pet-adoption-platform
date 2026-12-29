package com.clawpet.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.clawpet.entity.AdoptApplication;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDateTime;

public interface AdoptApplicationMapper extends BaseMapper<AdoptApplication> {

    @Delete("DELETE FROM adopt_application WHERE pet_id = #{petId}")
    void deleteByPetId(Long petId);

    /** 仅当申请仍为 pending 时更新审核结果，返回影响行数（并发下只有一个请求成功） */
    @Update("UPDATE adopt_application SET status = #{status}, review_user_id = #{reviewUserId}, "
            + "review_time = #{reviewTime}, reject_reason = COALESCE(#{rejectReason}, reject_reason) "
            + "WHERE id = #{id} AND status = 'pending'")
    int reviewIfPending(@Param("id") Long id,
                        @Param("status") String status,
                        @Param("reviewUserId") Long reviewUserId,
                        @Param("reviewTime") LocalDateTime reviewTime,
                        @Param("rejectReason") String rejectReason);

    /** 仅当申请仍为 pending 时置为 cancelled */
    @Update("UPDATE adopt_application SET status = 'cancelled', reject_reason = '用户自行取消' "
            + "WHERE id = #{id} AND status = 'pending'")
    int cancelIfPending(@Param("id") Long id);

    /** 仅当申请仍为 pending 时置为 expired */
    @Update("UPDATE adopt_application SET status = 'expired', reject_reason = '超时未审核，系统自动过期' "
            + "WHERE id = #{id} AND status = 'pending'")
    int expireIfPending(@Param("id") Long id);
}
