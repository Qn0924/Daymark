package com.nan.daymarkbackend.model.vo;

import lombok.Data;
import java.io.Serializable;

/**
 * 单个任务的累计专注统计
 */
@Data
public class TaskStudySumVO implements Serializable {
    /**
     * 任务id
     */
    private Long taskId;

    /**
     * 任务名称
     */
    private String taskName;

    /**
     * 任务专注时长
     */
    private Integer totalMinutes;

    /**
     * 任务专注次数
     */
    private Integer sessionCount;

    private static final long serialVersionUID = 1L;
}