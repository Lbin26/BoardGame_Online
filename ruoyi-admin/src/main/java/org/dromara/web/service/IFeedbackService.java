package org.dromara.web.service;

import org.dromara.web.domain.bo.FeedbackBo;
import org.dromara.web.domain.vo.FeedbackVo;

import java.util.List;

/**
 * 用户意见反馈业务接口。
 *
 * @author dicego
 */
public interface IFeedbackService {

    /** 提交意见（提交人取登录态） */
    void submit(FeedbackBo bo);

    /** 我提交的意见（当前登录用户） */
    List<FeedbackVo> listMine();

    /** 全部意见，status 可为空表示不过滤（仅超管） */
    List<FeedbackVo> listAll(String status);

    /** 标记单条意见为已查看（仅超管） */
    void handle(Long id);

    /** 一键标记全部待查看意见为已查看（仅超管） */
    void handleAll();
}
