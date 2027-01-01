package com.hpny.app.service.impl;

import com.hpny.app.model.Example;
import com.hpny.app.repository.ExampleRepository;
import com.hpny.app.service.ExampleService;
import com.hpny.framework.web.BusinessException;
import com.hpny.framework.web.CommonErrorCode;
import com.hpny.framework.web.PageQuery;
import com.hpny.framework.web.PageResult;
import com.hpny.framework.web.PageUtils;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;

/**
 * 示例业务实现：校验、排序分页与时间戳都在此层完成，Controller 只做协议转换。
 *
 * <p>内存实现下，写操作使用 {@code synchronized} 保证单实例内“名称唯一”校验与写入的原子性；
 * 多实例部署或替换为真实数据库时，必须改为数据库唯一约束，不能依赖 JVM 锁。</p>
 */
@Service
public class ExampleServiceImpl implements ExampleService {

    /** 允许的排序字段白名单，防止把前端输入直接当作排序属性。 */
    private static final Set<String> SORTABLE_FIELDS = Set.of("id", "name", "createdAt");

    private final ExampleRepository exampleRepository;

    public ExampleServiceImpl(ExampleRepository exampleRepository) {
        this.exampleRepository = exampleRepository;
    }

    @Override
    public PageResult<Example> page(PageQuery query) {
        // PageUtils 负责页码/每页条数/排序字段/排序方向的统一校验与解析。
        Pageable pageable = PageUtils.toPageable(query, SORTABLE_FIELDS);
        List<Example> all = new ArrayList<>(exampleRepository.findAll());
        Sort.Order order = pageable.getSort().stream().findFirst().orElse(null);
        if (order != null) {
            Comparator<Example> comparator = comparatorFor(order.getProperty());
            all.sort(order.isDescending() ? comparator.reversed() : comparator);
        }
        // 用 long 计算偏移，避免超大 pageNumber 乘 pageSize 溢出后 subList 越界。
        int from = (int) Math.min(pageable.getOffset(), all.size());
        int to = Math.min(from + pageable.getPageSize(), all.size());
        List<Example> pageContent = new ArrayList<>(all.subList(from, to));
        // 使用与排序解析一致的 query 生成分页元数据（页码从 1 开始）。
        return PageUtils.of(pageContent, all.size(), query);
    }

    @Override
    public Example getById(Long id) {
        return exampleRepository.findById(id).orElseThrow(() -> notFound(id));
    }

    @Override
    public synchronized Example create(Example example) {
        if (example == null || example.getName() == null || example.getName().trim().isEmpty()) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "名称不能为空");
        }
        String name = example.getName().trim();
        if (exampleRepository.findByName(name).isPresent()) {
            throw new BusinessException(CommonErrorCode.CONFLICT, "示例名称已存在: " + name);
        }
        LocalDateTime now = LocalDateTime.now();
        Example entity = new Example();
        entity.setName(name);
        entity.setDescription(example.getDescription());
        entity.setEnabled(example.getEnabled() == null ? Boolean.TRUE : example.getEnabled());
        entity.setCreatedAt(now);
        entity.setUpdatedAt(now);
        return exampleRepository.save(entity);
    }

    @Override
    public synchronized Example update(Long id, Example patch) {
        Example existing = exampleRepository.findById(id).orElseThrow(() -> notFound(id));
        if (patch == null || patch.getName() == null || patch.getName().trim().isEmpty()) {
            throw new BusinessException(CommonErrorCode.BAD_REQUEST, "名称不能为空");
        }
        String name = patch.getName().trim();
        if (!name.equals(existing.getName())) {
            exampleRepository.findByName(name)
                    .filter(other -> !id.equals(other.getId()))
                    .ifPresent(other -> {
                        throw new BusinessException(CommonErrorCode.CONFLICT, "示例名称已存在: " + name);
                    });
            existing.setName(name);
        }
        // description 是整体替换语义：传 null 即清空。
        existing.setDescription(patch.getDescription());
        if (patch.getEnabled() != null) {
            existing.setEnabled(patch.getEnabled());
        }
        existing.setUpdatedAt(LocalDateTime.now());
        return exampleRepository.save(existing);
    }

    @Override
    public synchronized void delete(Long id) {
        if (!exampleRepository.deleteById(id)) {
            throw notFound(id);
        }
    }

    private Comparator<Example> comparatorFor(String property) {
        return switch (property) {
            case "id" -> Comparator.comparing(Example::getId);
            case "name" -> Comparator.comparing(Example::getName);
            case "createdAt" -> Comparator.comparing(Example::getCreatedAt);
            // 理论上 PageUtils 白名单已拦截；这里兜底，防止绕过 PageUtils 直接调用。
            default -> throw new BusinessException(CommonErrorCode.BAD_REQUEST, "不支持的排序字段: " + property);
        };
    }

    private BusinessException notFound(Long id) {
        return new BusinessException(CommonErrorCode.NOT_FOUND, "示例不存在: " + id);
    }
}
