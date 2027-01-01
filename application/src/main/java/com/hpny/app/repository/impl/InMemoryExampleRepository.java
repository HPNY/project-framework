package com.hpny.app.repository.impl;

import com.hpny.app.model.Example;
import com.hpny.app.repository.ExampleRepository;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.stream.Collectors;

/**
 * 示例仓储的内存实现：不依赖数据库或 Redis，应用重启后数据丢失。
 *
 * <p>仅用于演示分层与测试。真实项目请替换为 JPA/MyBatis 实现，并用数据库唯一约束保证名称唯一，
 * 不要依赖本类或 Service 中的 {@code synchronized} 做跨实例的并发控制。</p>
 */
@Repository
public class InMemoryExampleRepository implements ExampleRepository {

    /** 按主键升序保存，未显式排序时遍历顺序稳定（与写入顺序一致）。 */
    private final Map<Long, Example> store = new ConcurrentSkipListMap<>();
    private final AtomicLong idGenerator = new AtomicLong();

    @Override
    public Example save(Example example) {
        if (example == null) {
            throw new IllegalArgumentException("example 不能为 null");
        }
        Example snapshot = example.copy();
        if (snapshot.getId() == null) {
            snapshot.setId(idGenerator.incrementAndGet());
        }
        store.put(snapshot.getId(), snapshot);
        return snapshot.copy();
    }

    @Override
    public Optional<Example> findById(Long id) {
        if (id == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(store.get(id)).map(Example::copy);
    }

    @Override
    public Optional<Example> findByName(String name) {
        if (name == null) {
            return Optional.empty();
        }
        return store.values().stream()
                .filter(example -> name.equals(example.getName()))
                .findFirst()
                .map(Example::copy);
    }

    @Override
    public List<Example> findAll() {
        return store.values().stream().map(Example::copy).collect(Collectors.toList());
    }

    @Override
    public boolean deleteById(Long id) {
        return id != null && store.remove(id) != null;
    }

    @Override
    public void deleteAll() {
        store.clear();
        // 同时重置主键序列，便于测试用例得到稳定的 id。
        idGenerator.set(0L);
    }
}
