package com.nan.daymarkbackend.model.vo;

import com.nan.daymarkbackend.model.entity.PointRecord;
import lombok.Data;

import java.io.Serializable;
import java.util.Date;

/**
 * 积分流水展示 VO
 */
@Data
public class PointRecordVO implements Serializable {

    /**
     * 流水 id
     */
    private Long id;

    /**
     * 用户 id
     */
    private Long userId;

    /**
     * 打卡记录 id
     */
    private Long recordId;

    /**
     * 用户昵称
     */
    private String userName;

    /**
     * 用户头像
     */
    private String userAvatar;

    /**
     * 打卡任务名
     */
    private String taskName;

    /**
     * 积分变动值
     */
    private Integer points;

    /**
     * 来源
     */
    private String source;

    /**
     * 描述
     */
    private String description;

    /**
     * 创建时间
     */
    private Date createTime;

    private static final long serialVersionUID = 1L;

    public static PointRecordVO ObjToVO(PointRecord record) {
        PointRecordVO vo = new PointRecordVO();
        vo.setId(record.getId());
        vo.setUserId(record.getUserId());
        vo.setRecordId(record.getRecordId());
        vo.setPoints(record.getPoints());
        vo.setSource(record.getSource());
        vo.setDescription(record.getDescription());
        vo.setCreateTime(record.getCreateTime());
        return vo;
    }
}