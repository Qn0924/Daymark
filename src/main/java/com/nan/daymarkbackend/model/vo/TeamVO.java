package com.nan.daymarkbackend.model.vo;

import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 我加入的团队
 */
@Data
public class TeamVO implements Serializable {

    /**
     * 团队id
     */
    private Long teamId;

    /**
     * 团队名称
     */
    private String teamName;

    /**
     * 团队简介
     */
    private String description;

    /**
     * 团队状态
     */
    private String teamStatus;

    /**
     * 负责人id
     */
    private Long ownerUserId;

    /**
     * 团队角色
     */
    private String myRole;

    /**
     * 加入方式
     */
    private String joinType;

    /**
     * 加入时间
     */
    private Date joinTime;

    /**
     * 任务id
      */
    private Long taskId;

    /**
     * 任务名称
     */
    private String taskName;

    /**
     * 任务分类
     */
    private String taskCategory;

    /**
     * 任务状态
     */
    private String taskStatus;

    /**
     * 任务开始时间
     */
    private Date startDate;

    /**
     * 任务结束时间
     */
    private Date endDate;

    /**
     * 任务要求时长
     */
    private Integer requireDuration;

    /**
     * 是否需要照片
     */
    private Integer requirePhoto;

    private static final long serialVersionUID = 1L;
}