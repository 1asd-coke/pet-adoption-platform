package com.clawpet.service.impl;

import com.clawpet.common.BusinessException;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.clawpet.entity.PetCategory;
import com.clawpet.entity.PetInfo;
import com.clawpet.mapper.PetCategoryMapper;
import com.clawpet.mapper.PetInfoMapper;
import com.clawpet.service.CategoryService;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Caching;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 分类服务实现 - 分类 CRUD，含缓存管理
 */
@Service
public class CategoryServiceImpl implements CategoryService {

    private final PetCategoryMapper categoryMapper;
    private final PetInfoMapper petInfoMapper;

    public CategoryServiceImpl(PetCategoryMapper categoryMapper, PetInfoMapper petInfoMapper) {
        this.categoryMapper = categoryMapper;
        this.petInfoMapper = petInfoMapper;
    }

    /**
     * 获取所有分类列表（缓存 30 分钟）
     */
    @Override
    @Cacheable(value = "categoryList")
    public List<PetCategory> listAll() {
        return categoryMapper.selectList(
                new LambdaQueryWrapper<PetCategory>()
                        .orderByAsc(PetCategory::getSort)
                        .orderByAsc(PetCategory::getId));
    }

    /**
     * 根据 ID 获取分类
     */
    @Override
    public PetCategory getById(Long id) {
        PetCategory category = categoryMapper.selectById(id);
        if (category == null) {
            throw BusinessException.notFound("分类不存在");
        }
        return category;
    }

    /**
     * 新建分类，清除缓存
     */
    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "categoryList", allEntries = true),
            @CacheEvict(value = "statsDashboard", allEntries = true)
    })
    public Long create(PetCategory category) {
        categoryMapper.insert(category);
        return category.getId();
    }

    /**
     * 更新分类，清除缓存
     */
    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "categoryList", allEntries = true),
            @CacheEvict(value = "statsDashboard", allEntries = true)
    })
    public void update(PetCategory category) {
        PetCategory existing = categoryMapper.selectById(category.getId());
        if (existing == null) {
            throw BusinessException.notFound("分类不存在");
        }
        categoryMapper.updateById(category);
    }

    /**
     * 删除分类，清除缓存
     */
    @Override
    @Transactional
    @Caching(evict = {
            @CacheEvict(value = "categoryList", allEntries = true),
            @CacheEvict(value = "statsDashboard", allEntries = true)
    })
    public void delete(Long id) {
        PetCategory existing = categoryMapper.selectById(id);
        if (existing == null) {
            throw BusinessException.notFound("分类不存在");
        }
        Long petCount = petInfoMapper.selectCount(
                new LambdaQueryWrapper<PetInfo>().eq(PetInfo::getCategoryId, id));
        if (petCount != null && petCount > 0) {
            throw BusinessException.conflict("该分类下还有 " + petCount + " 只宠物，请先迁移后再删除");
        }
        categoryMapper.deleteById(id);
    }
}
