package com.clawpet.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.clawpet.common.BusinessException;
import com.clawpet.entity.Blacklist;
import com.clawpet.entity.User;
import com.clawpet.mapper.BlacklistMapper;
import com.clawpet.mapper.UserMapper;
import com.clawpet.service.BlacklistService;
import com.clawpet.util.MaskUtil;
import com.clawpet.util.PageLimits;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service
public class BlacklistServiceImpl implements BlacklistService {

    private final BlacklistMapper blacklistMapper;
    private final UserMapper userMapper;

    public BlacklistServiceImpl(BlacklistMapper blacklistMapper, UserMapper userMapper) {
        this.blacklistMapper = blacklistMapper;
        this.userMapper = userMapper;
    }

    @Override
    public boolean isBlacklisted(Long userId) {
        if (userId == null) return false;
        LocalDateTime now = LocalDateTime.now();
        List<Blacklist> hits = blacklistMapper.selectList(
                new LambdaQueryWrapper<Blacklist>()
                        .eq(Blacklist::getUserId, userId)
                        .and(w -> w.isNull(Blacklist::getExpiresAt).or().gt(Blacklist::getExpiresAt, now))
                        .last("LIMIT 1"));
        return !hits.isEmpty();
    }

    @Override
    @Transactional
    public Blacklist add(Long userId, String reason, String evidence, Long createdBy, LocalDateTime expiresAt) {
        if (userId == null) throw BusinessException.badRequest("用户ID不能为空");
        if (reason == null || reason.isBlank()) throw BusinessException.badRequest("拉黑原因不能为空");
        User user = userMapper.selectById(userId);
        if (user == null) throw BusinessException.notFound("用户不存在");
        if (expiresAt != null && expiresAt.isBefore(LocalDateTime.now())) {
            throw BusinessException.badRequest("到期时间不能早于当前时间");
        }
        Blacklist item = new Blacklist();
        item.setUserId(userId);
        item.setReason(reason.trim().length() > 500 ? reason.trim().substring(0, 500) : reason.trim());
        item.setEvidence(evidence == null ? "" : evidence.trim());
        item.setCreatedBy(createdBy);
        item.setExpiresAt(expiresAt);
        blacklistMapper.insert(item);
        return item;
    }

    @Override
    @Transactional
    public void remove(Long id) {
        Blacklist item = blacklistMapper.selectById(id);
        if (item == null) throw BusinessException.notFound("黑名单记录不存在");
        blacklistMapper.deleteById(id);
    }

    @Override
    public Page<Blacklist> list(int page, int size) {
        Page<Blacklist> p = new Page<>(PageLimits.page(page), PageLimits.size(size));
        Page<Blacklist> result = blacklistMapper.selectPage(p,
                new LambdaQueryWrapper<Blacklist>().orderByDesc(Blacklist::getCreatedAt));
        for (Blacklist item : result.getRecords()) {
            User user = userMapper.selectById(item.getUserId());
            if (user != null) {
                item.setUsername(user.getUsername());
                item.setNickname(user.getNickname());
                item.setPhone(MaskUtil.maskPhone(user.getPhone()));
            }
        }
        return result;
    }
}
