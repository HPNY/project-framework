package com.hpny.app.service;

import com.hpny.app.model.Example;
import com.hpny.framework.web.PageQuery;
import com.hpny.framework.web.PageResult;

/**
 * 示例业务服务。接口只依赖领域模型与框架分页模型，不依赖 Web DTO，便于替换存储实现与单元测试。
 */
public interface ExampleService {

    /**
     * 分页查询。页码从 1 开始；排序字段仅允许 id / name / createdAt，非法值抛 400 业务异常。
     */
    PageResult<Example> page(PageQuery query);

    /** 按主键查询；不存在抛 404 业务异常。 */
    Example getById(Long id);

    /** 创建示例；名称为空或重复时分别抛 400 / 409 业务异常。 */
    Example create(Example example);

    /**
     * 更新示例：name 必填；description 按传入值整体替换（传 null 表示清空）；
     * enabled 为空时保持原值。
     */
    Example update(Long id, Example patch);

    /** 删除示例；不存在抛 404 业务异常。 */
    void delete(Long id);
}
