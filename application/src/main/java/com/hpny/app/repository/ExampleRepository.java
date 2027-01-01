package com.hpny.app.repository;

import com.hpny.app.model.Example;

import java.util.List;
import java.util.Optional;

/**
 * 示例仓储接口。真实项目可替换为 JPA Repository 或 MyBatis Mapper 的实现，Service 无需感知存储细节。
 */
public interface ExampleRepository {

    /**
     * 保存（新增或更新）。id 为空时由实现生成主键。返回的是存储快照的副本。
     */
    Example save(Example example);

    /** 按主键查询，返回副本。 */
    Optional<Example> findById(Long id);

    /** 按名称查询，用于业务唯一性校验。 */
    Optional<Example> findByName(String name);

    /** 查询全部，返回副本列表。示例数据量小，由 Service 负责排序与分页。 */
    List<Example> findAll();

    /** 按主键删除；不存在时返回 false。 */
    boolean deleteById(Long id);

    /** 清空全部数据。内存示例用于测试隔离与本地重置；替换为真实仓储后按需删除。 */
    void deleteAll();
}
