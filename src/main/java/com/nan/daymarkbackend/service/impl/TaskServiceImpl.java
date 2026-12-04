package com.nan.daymarkbackend.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.DateTime;
import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.nan.daymarkbackend.exception.BusinessException;
import com.nan.daymarkbackend.exception.ErrorCode;
import com.nan.daymarkbackend.exception.ThrowUtils;
import com.nan.daymarkbackend.model.dto.task.*;
import com.nan.daymarkbackend.model.entity.*;
import com.nan.daymarkbackend.model.enums.*;
import com.nan.daymarkbackend.model.vo.TaskStudySumVO;
import com.nan.daymarkbackend.service.*;
import com.nan.daymarkbackend.mapper.TaskMapper;
import org.springframework.context.annotation.Lazy;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import javax.annotation.Resource;
import java.util.*;
import java.util.stream.Collectors;

/**
* @author 21289
* @description 针对表【task_record(任务与打卡合并宽表)】的数据库操作Service实现
* @createDate 2026-11-08 17:08:34
*/
@Service
public class TaskServiceImpl extends ServiceImpl<TaskMapper, Task>
    implements TaskService {

    @Resource
    private TeamService teamService;

    @Lazy
    @Resource
    private TeamMemberService teamMemberService;

    @Lazy
    @Resource
    private StudytimeService studytimeService;

    @Resource
    private UserService userService;

    @Resource
    private PointRecordService pointRecordService;

    /**
     * 添加任务
     * @param taskAddRequest
     * @param loginUser
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long addTask(TaskAddRequest taskAddRequest, User loginUser) {
        //校验参数
        ThrowUtils.throwIf(taskAddRequest == null, ErrorCode.PARAMS_ERROR, "请求数据为空");
        ThrowUtils.throwIf(loginUser == null || loginUser.getId() == null, ErrorCode.NOT_LOGIN_ERROR);

        String taskName = StrUtil.trim(taskAddRequest.getTaskName());
        ThrowUtils.throwIf(StrUtil.isBlank(taskName), ErrorCode.PARAMS_ERROR, "任务名不能为空");
        ThrowUtils.throwIf(taskName.length() > 250, ErrorCode.PARAMS_ERROR, "任务名不能超过 250 个字符");

        String description = taskAddRequest.getDescription();
        ThrowUtils.throwIf(description!=null&&description.length() > 512, ErrorCode.PARAMS_ERROR, "任务说明不能超过 512 个字符");

        Integer requireDuration = taskAddRequest.getRequireDuration();
        ThrowUtils.throwIf(requireDuration == null || requireDuration <= 0 || requireDuration > 480, ErrorCode.PARAMS_ERROR, "要求时长必须在 1~480 分钟之间");
        ThrowUtils.throwIf(taskAddRequest.getRequirePhoto() != null && taskAddRequest.getRequirePhoto() != 0 && taskAddRequest.getRequirePhoto() != 1, ErrorCode.PARAMS_ERROR, "是否需要照片只能为 0 或 1");

        Date startDate = taskAddRequest.getStartDate();
        Date endDate = taskAddRequest.getEndDate();
        ThrowUtils.throwIf(startDate == null || endDate == null, ErrorCode.PARAMS_ERROR, "任务起止时间不能为空");
        ThrowUtils.throwIf(!endDate.after(startDate), ErrorCode.PARAMS_ERROR, "任务结束日期必须晚于开始日期");

        Date tomorrowStart = DateUtil.beginOfDay(DateUtil.tomorrow());
        ThrowUtils.throwIf(endDate.before(tomorrowStart), ErrorCode.PARAMS_ERROR, "任务结束日期不满足要求，无法通过审核");

        //创建打卡团队
        Team team = new Team();
        team.setTeamName(taskName + "打卡团");
        team.setDescription(description);
        team.setOwnerUserId(loginUser.getId());
        team.setStatus(TeamStatusEnum.ACTIVE.getValue());
        ThrowUtils.throwIf(!teamService.save(team), ErrorCode.OPERATION_ERROR, "创建打卡团失败");

        //创建人自动为团长（团成员）
        TeamMember teamMember = new TeamMember();
        teamMember.setTeamId(team.getId());
        teamMember.setUserId(loginUser.getId());
        teamMember.setRole(TeamMemberRoleEnum.OWNER.getValue());
        teamMember.setStatus(TeamMemberStatusEnum.ACTIVE.getValue());
        teamMember.setJoinType(TeamJoinTypeEnum.CREATE.getValue());
        teamMember.setJoinTime(new Date());
        ThrowUtils.throwIf(!teamMemberService.save(teamMember), ErrorCode.OPERATION_ERROR, "创建团长失败");

        //创建任务
        Long taskId = IdWorker.getId();
        Task taskRecord = new Task();
        taskRecord.setTaskId(taskId);
        taskRecord.setTeamId(team.getId());
        taskRecord.setCreatorUserId(loginUser.getId());
        taskRecord.setTaskName(taskName);
        taskRecord.setTaskCategory(taskAddRequest.getTaskCategory());
        taskRecord.setDescription(description);
        taskRecord.setRequireDuration(requireDuration);
        taskRecord.setRequirePhoto(taskAddRequest.getRequirePhoto());
        taskRecord.setStartDate(startDate);
        taskRecord.setEndDate(endDate);
        taskRecord.setTaskStatus(TaskStatusEnum.OPEN.getValue());
        taskRecord.setTaskCreateTime(new Date());
        taskRecord.setRecordStatus("normal");
        taskRecord.setPoints(0);
        ThrowUtils.throwIf(!this.save(taskRecord), ErrorCode.OPERATION_ERROR, "创建任务失败");

        return taskRecord.getTaskId();

    }

    /**
     * 管理员审核任务
     * @param taskAuditRequest
     * @param loginUser
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean auditTask(TaskAuditRequest taskAuditRequest, User loginUser) {
        //校验参数
        ThrowUtils.throwIf(taskAuditRequest==null,ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null || loginUser.getId() == null, ErrorCode.NOT_LOGIN_ERROR);
        String newTaskStatus;
        Boolean approved = taskAuditRequest.getApproved();
        ThrowUtils.throwIf(approved==null,ErrorCode.PARAMS_ERROR,"未给审核结果");

        //查任务定义行
        Task task=this.lambdaQuery()
                .eq(Task::getTaskId,taskAuditRequest.getTaskId())
                .isNull(Task::getUserId)
                .one();
        if(task==null){
            throw new BusinessException(ErrorCode.NOT_FOUND_ERROR,"任务不存在");
        }
        if(!TaskStatusEnum.PENDING.getValue().equals(task.getTaskStatus())){
            throw new BusinessException(ErrorCode.PARAMS_ERROR,"任务已审核过");
        }

        //操作数据库更新status值
        if(!approved){
            newTaskStatus=TaskStatusEnum.REJECTED.getValue();
        }else {
            Date tomorrowStart = DateUtil.beginOfDay(DateUtil.tomorrow());
            ThrowUtils.throwIf(task.getEndDate() == null || task.getEndDate().before(tomorrowStart), ErrorCode.PARAMS_ERROR, "任务已过期，无法通过，请驳回让创建者修改");
            newTaskStatus = TaskStatusEnum.OPEN.getValue();
        }
        boolean taskResult = this.lambdaUpdate()
                .eq(Task::getTaskId, taskAuditRequest.getTaskId())
                .isNull(Task::getUserId)
                .eq(Task::getTaskStatus, TaskStatusEnum.PENDING.getValue())
                .set(Task::getTaskStatus, newTaskStatus)
                .set(Task::getAuditTime, new Date())
                .update();
        ThrowUtils.throwIf(!taskResult,ErrorCode.OPERATION_ERROR,"数据库操作失败");

        //更新团队status值
        String newTeamStatus;
        if(!approved){
            newTeamStatus=TeamStatusEnum.REJECTED.getValue();
        }else {
            newTeamStatus = TeamStatusEnum.ACTIVE.getValue();
        }

        boolean teamResult = teamService.lambdaUpdate()
                .eq(Team::getId, task.getTeamId())
                .eq(Team::getStatus, TeamStatusEnum.PENDING.getValue())
                .set(Team::getStatus, newTeamStatus)
                .set(Team::getTeamName,task.getTaskName()+"打卡团")
                .update();
        ThrowUtils.throwIf(!teamResult, ErrorCode.OPERATION_ERROR, "打卡团状态异常");

        return true;
    }

//    /**
//     * 重新提交任务
//     * @param taskResubmitRequest
//     * @param loginUser
//     * @return
//     */
//    @Override
//    @Transactional(rollbackFor = Exception.class)
//    public Boolean resubmitTask(TaskResubmitRequest taskResubmitRequest, User loginUser) {
//        ThrowUtils.throwIf(taskResubmitRequest==null,ErrorCode.PARAMS_ERROR);
//        ThrowUtils.throwIf(loginUser==null,ErrorCode.NOT_LOGIN_ERROR,"未登录");
//        //校验参数
//        String taskName = StrUtil.trim(taskResubmitRequest.getTaskName());
//        ThrowUtils.throwIf(StrUtil.isBlank(taskName), ErrorCode.PARAMS_ERROR, "任务名不能为空");
//        ThrowUtils.throwIf(taskName.length() > 250, ErrorCode.PARAMS_ERROR, "任务名不能超过 250 个字符");
//
//        String description = taskResubmitRequest.getDescription();
//        ThrowUtils.throwIf(description!=null&&description.length() > 512, ErrorCode.PARAMS_ERROR, "任务说明不能超过 512 个字符");
//
//        Integer requireDuration = taskResubmitRequest.getRequireDuration();
//        ThrowUtils.throwIf(requireDuration == null || requireDuration <= 0 || requireDuration > 480, ErrorCode.PARAMS_ERROR, "要求时长必须在 1~480 分钟之间");
//
//        Date tomorrowStart = DateUtil.beginOfDay(DateUtil.tomorrow());
//        ThrowUtils.throwIf(taskResubmitRequest.getEndDate() == null || taskResubmitRequest.getEndDate().before(tomorrowStart), ErrorCode.PARAMS_ERROR, "任务结束日期不满足要求，无法通过审核");
//
//        //查询查询提交修改的任务
//        Task task = this.lambdaQuery()
//                .eq(Task::getTaskId, taskResubmitRequest.getTaskId())
//                .isNull(Task::getUserId)
//                .one();
//        ThrowUtils.throwIf(task == null, ErrorCode.NOT_FOUND_ERROR, "任务不存在");
//
//        ThrowUtils.throwIf(!task.getCreatorUserId().equals(loginUser.getId()),
//                ErrorCode.NO_AUTH_ERROR, "只有任务创建者可以重新提交");
//
//        ThrowUtils.throwIf(!Arrays.asList(
//                        TaskStatusEnum.PENDING.getValue(),
//                        TaskStatusEnum.REJECTED.getValue(),
//                        TaskStatusEnum.OPEN.getValue()).contains(task.getTaskStatus()),
//                ErrorCode.OPERATION_ERROR, "当前状态不允许修改任务信息");
//
//        Date endDate = taskResubmitRequest.getEndDate();
//        ThrowUtils.throwIf(task.getStartDate() != null && !endDate.after(task.getStartDate()), ErrorCode.PARAMS_ERROR, "结束日期不能早于开始日期");
//
//        //回到待审核
//        boolean taskResult = this.lambdaUpdate()
//                .eq(Task::getTaskId, taskResubmitRequest.getTaskId())
//                .isNull(Task::getUserId)
//                .in(Task::getTaskStatus, Arrays.asList(
//                        TaskStatusEnum.PENDING.getValue(),
//                        TaskStatusEnum.REJECTED.getValue(),
//                        TaskStatusEnum.OPEN.getValue()))
//                .set(Task::getTaskName, taskName)
//                .set(Task::getDescription, description)
//                .set(Task::getRequireDuration, requireDuration)
//                .set(Task::getEndDate, endDate)
//                .set(Task::getTaskStatus, TaskStatusEnum.OPEN.getValue())
//                .set(Task::getAuditTime, new Date())
//                .update();
//        ThrowUtils.throwIf(!taskResult, ErrorCode.OPERATION_ERROR, "数据库任务更新失败");
//
//        //团队回到待审核
//        boolean teamUpdated = teamService.lambdaUpdate()
//                .eq(Team::getId, task.getTeamId())
//                .in(Team::getStatus, Arrays.asList(
//                        TeamStatusEnum.PENDING.getValue(),
//                        TeamStatusEnum.REJECTED.getValue(),
//                        TeamStatusEnum.ACTIVE.getValue()))
//                .set(Team::getStatus, TeamStatusEnum.ACTIVE.getValue())
//                .set(Team::getTeamName,taskName+"打卡团")
//                .update();
//        ThrowUtils.throwIf(!teamUpdated, ErrorCode.OPERATION_ERROR, "数据库团队更新失败");
//
//        return true;
//    }

    /**
     * 查询我创建的任务
     * @param taskQueryRequest
     * @param loginUser
     * @return
     */
    @Override
    public Page<Task> listMyTask(TaskQueryRequest taskQueryRequest, User loginUser) {
        ThrowUtils.throwIf(taskQueryRequest == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null,ErrorCode.NOT_LOGIN_ERROR);

        long current = taskQueryRequest.getCurrent();
        long pageSize = taskQueryRequest.getPageSize();
        ThrowUtils.throwIf(current <= 0 || pageSize <= 0, ErrorCode.PARAMS_ERROR, "分页参数不合法");

        closeExpiredTasks();

        QueryWrapper<Task> queryWrapper = new QueryWrapper<Task>()
                .eq("creatorUserId", loginUser.getId())
                .isNull("userId")
                .eq(StrUtil.isNotBlank(taskQueryRequest.getTaskCategory()), "taskCategory", taskQueryRequest.getTaskCategory())
                .like(StrUtil.isNotBlank(taskQueryRequest.getTaskName()), "taskName", StrUtil.trim(taskQueryRequest.getTaskName()));

        if (StrUtil.isNotBlank(taskQueryRequest.getTaskStatus())) {
            // 用枚举校验，防止传入任意字符串
            ThrowUtils.throwIf(TaskStatusEnum.getEnumByValue(taskQueryRequest.getTaskStatus()) == null, ErrorCode.PARAMS_ERROR, "任务状态不合法");
            queryWrapper.eq("taskStatus", taskQueryRequest.getTaskStatus());
        }

        queryWrapper.orderByDesc("taskCreateTime");
        return this.page(new Page<>(current, pageSize), queryWrapper);
    }

    /**
     * 展示任务
     * @param taskQueryRequest
     * @param loginUser
     * @return
     */
    @Override
    public Page<Task> listTaskByPage(TaskQueryRequest taskQueryRequest,User loginUser) {
        ThrowUtils.throwIf(taskQueryRequest == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null,ErrorCode.NOT_LOGIN_ERROR);

        long current = taskQueryRequest.getCurrent();
        long pageSize = taskQueryRequest.getPageSize();
        ThrowUtils.throwIf(current <= 0 || pageSize <= 0, ErrorCode.PARAMS_ERROR, "分页参数不合法");

        String taskName = StrUtil.trim(taskQueryRequest.getTaskName());

        closeExpiredTasks();

        QueryWrapper<Task> queryWrapper = new QueryWrapper<Task>()
                .isNull("userId")
                .in("taskStatus", Arrays.asList(
                        TaskStatusEnum.OPEN.getValue(),
                        TaskStatusEnum.CLOSE.getValue()))
                .like(StrUtil.isNotBlank(taskName), "taskName", taskName)
                .orderByDesc("taskCreateTime");

        return this.page(new Page<>(current, pageSize), queryWrapper);
    }

    /**
     * 正常打卡
     * @param taskCheckinRequest
     * @param loginUser
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Long checkin(TaskCheckinRequest taskCheckinRequest, User loginUser) {
        checkRequest(taskCheckinRequest, loginUser);
        return doCheckin(taskCheckinRequest, loginUser, "normal");
    }

    /**
     * 补卡
     * @param taskCheckinRequest
     * @param loginUser
     * @return
     */
    @Transactional(rollbackFor = Exception.class)
    @Override
    public Long makeup(TaskCheckinRequest taskCheckinRequest, User loginUser) {
        checkRequest(taskCheckinRequest, loginUser);
        return doCheckin(taskCheckinRequest, loginUser, "repair");
    }

    /**
     * 查询当前用户指定日期范围内的打卡记录给日历用
     * @param taskCheckinCalendarRequest   日期范围
     * @param loginUser 当前登录用户
     * @return
     */
    @Override
    public List<Task> listCheckinCalendar(TaskCheckinCalendarRequest taskCheckinCalendarRequest, User loginUser) {
        ThrowUtils.throwIf(taskCheckinCalendarRequest == null || taskCheckinCalendarRequest.getStartDate() == null || taskCheckinCalendarRequest.getEndDate() == null, ErrorCode.PARAMS_ERROR, "请选择日期范围");
        ThrowUtils.throwIf(loginUser == null || loginUser.getId() == null, ErrorCode.NOT_LOGIN_ERROR);

        Date startDate = DateUtil.beginOfDay(taskCheckinCalendarRequest.getStartDate());
        Date endDate = DateUtil.endOfDay(taskCheckinCalendarRequest.getEndDate());
        ThrowUtils.throwIf(startDate.after(endDate), ErrorCode.PARAMS_ERROR, "日期范围不合法");
        // 日历网格最多 6 周，限制范围，避免一次拉全表
        ThrowUtils.throwIf(DateUtil.betweenDay(startDate, endDate, true) > 62, ErrorCode.PARAMS_ERROR, "日期范围不能超过 62 天");

        return this.lambdaQuery()
                // userId 只取登录态，禁止前端指定
                .eq(Task::getUserId, loginUser.getId())
                // userId 非空的行就是打卡记录行
                .between(Task::getCheckinDate, startDate, endDate)
                .orderByAsc(Task::getCheckinDate)
                .orderByAsc(Task::getCheckinTime)
                .list();
    }

    /**
     * 删除任务，解散团队
     * @param taskDeleteRequest
     * @param loginUser
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean deleteTask(TaskDeleteRequest taskDeleteRequest, User loginUser) {
        //校验参数
        ThrowUtils.throwIf(taskDeleteRequest == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NOT_LOGIN_ERROR);

        //任务是否存在
        Long taskId = taskDeleteRequest.getTaskId();
        Task task = this.lambdaQuery()
                .eq(Task::getTaskId, taskId)
                .isNull(Task::getUserId)
                .one();
        ThrowUtils.throwIf(task == null, ErrorCode.NOT_FOUND_ERROR, "任务不存在");

        //校验身份
        ThrowUtils.throwIf(!task.getCreatorUserId().equals(loginUser.getId())&&!UserRoleEnum.ADMIN.getValue().equals(loginUser.getUserRole()),ErrorCode.NO_AUTH_ERROR, "只有任务创建人或管理员可以删除任务");

        boolean result = this.removeById(task.getId());
        ThrowUtils.throwIf(!result,ErrorCode.OPERATION_ERROR,"任务删除失败");

        //解散队伍
        Long teamId = task.getTeamId();
        boolean result1 = teamService.removeById(teamId);
        ThrowUtils.throwIf(!result1,ErrorCode.OPERATION_ERROR,"团队删除失败");

        teamMemberService.lambdaUpdate()
                .eq(TeamMember::getTeamId, teamId)
                .eq(TeamMember::getStatus, TeamMemberStatusEnum.ACTIVE.getValue())
                .set(TeamMember::getStatus, TeamMemberStatusEnum.LEFT.getValue())
                .set(TeamMember::getLeaveTime, new Date())
                .set(TeamMember::getLeaveReason, "任务删除，团队解散")
                .set(TeamMember::getLeaveUserId, loginUser.getId())
                .update();


        studytimeService.lambdaUpdate()
                .eq(Studytime::getTeamId, teamId)
                .eq(Studytime::getStatus, "running")
                .set(Studytime::getStatus, "expired")
                .set(Studytime::getEndTime, new Date())
                .update();

        return true;

    }

    /**
     * 统计当前用户每个任务累计专注时长
     * @param loginUser
     * @return
     */
    @Override
    public List<TaskStudySumVO> listMyTaskStudySum(User loginUser) {
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NOT_LOGIN_ERROR);

        List<Studytime> records = studytimeService.lambdaQuery()
                .eq(Studytime::getUserId, loginUser.getId())
                .eq(Studytime::getStatus, "finished")
                .list();

        //按 taskId 汇总分钟数和次数
        Map<Long, Integer> minutesMap = new HashMap<>();
        Map<Long, Integer> countMap = new HashMap<>();
        for (Studytime studytime : records) {
            Long taskId = studytime.getTaskId();
            if (taskId == null) {
                continue;
            }

            int duration;
            if (studytime.getDuration() == null) {
                duration = 0;
            } else {
                duration = studytime.getDuration();
            }

            minutesMap.put(taskId, minutesMap.getOrDefault(taskId, 0) + duration);
            countMap.put(taskId, countMap.getOrDefault(taskId, 0) + 1);
        }
        if (minutesMap.isEmpty()) {
            return new ArrayList<>();
        }

        //批量查任务名
        List<Task> tasks = this.lambdaQuery()
                .in(Task::getTaskId, minutesMap.keySet())
                .isNull(Task::getUserId)
                .list();
        Map<Long, String> nameMap = new HashMap<>();
        for (Task task : tasks) {
            nameMap.put(task.getTaskId(), task.getTaskName());
        }

        //组装结果
        List<TaskStudySumVO> result = new ArrayList<>();
        for (Long taskId : minutesMap.keySet()) {
            TaskStudySumVO vo = new TaskStudySumVO();
            vo.setTaskId(taskId);
            vo.setTaskName(nameMap.get(taskId));
            vo.setTotalMinutes(minutesMap.get(taskId));
            vo.setSessionCount(countMap.get(taskId));
            result.add(vo);
        }

        // 按时长从高到低排序
        for (int i = 0; i < result.size(); i++) {
            for (int j = 0; j + 1 < result.size() - i; j++) {
                if (result.get(j).getTotalMinutes() < result.get(j + 1).getTotalMinutes()) {
                    TaskStudySumVO temp = result.get(j);
                    result.set(j, result.get(j + 1));
                    result.set(j + 1, temp);
                }
            }
        }
        return result;

    }

    /**
     * 编辑任务
     * @param taskEditRequest
     * @param loginUser
     * @return
     */
    @Override
    @Transactional(rollbackFor = Exception.class)
    public Boolean editTask(TaskResubmitRequest taskEditRequest, User loginUser) {
        ThrowUtils.throwIf(taskEditRequest == null, ErrorCode.PARAMS_ERROR);
        ThrowUtils.throwIf(loginUser == null, ErrorCode.NOT_LOGIN_ERROR);

        String taskName = StrUtil.trim(taskEditRequest.getTaskName());
        ThrowUtils.throwIf(StrUtil.isBlank(taskName), ErrorCode.PARAMS_ERROR, "任务名不能为空");

        String description = taskEditRequest.getDescription();
        ThrowUtils.throwIf(description != null && description.length() > 512, ErrorCode.PARAMS_ERROR, "任务说明不能超过 512 个字符");

        Integer requireDuration = taskEditRequest.getRequireDuration();
        ThrowUtils.throwIf(requireDuration == null || requireDuration <= 0 || requireDuration > 480, ErrorCode.PARAMS_ERROR, "要求时长必须在 1~480 分钟之间");

        Date endDate = taskEditRequest.getEndDate();
        Date tomorrowStart = DateUtil.beginOfDay(DateUtil.tomorrow());
        ThrowUtils.throwIf(endDate == null || endDate.before(tomorrowStart), ErrorCode.PARAMS_ERROR, "结束日期至少为明天");

        Task task = this.lambdaQuery()
                .eq(Task::getTaskId, taskEditRequest.getTaskId())
                .isNull(Task::getUserId)
                .one();
        ThrowUtils.throwIf(task == null, ErrorCode.NOT_FOUND_ERROR, "任务不存在");
        ThrowUtils.throwIf(!task.getCreatorUserId().equals(loginUser.getId()), ErrorCode.NO_AUTH_ERROR, "只有任务创建者可以编辑任务");
        ThrowUtils.throwIf(task.getStartDate() != null && !endDate.after(task.getStartDate()), ErrorCode.PARAMS_ERROR, "结束日期不能早于开始日期");

        boolean taskResult = this.lambdaUpdate()
                .eq(Task::getTaskId, taskEditRequest.getTaskId())
                .isNull(Task::getUserId)
                .set(Task::getTaskName, taskName)
                .set(Task::getDescription, description)
                .set(Task::getRequireDuration, requireDuration)
                .set(Task::getEndDate, endDate)
                .update();
        ThrowUtils.throwIf(!taskResult, ErrorCode.OPERATION_ERROR, "数据库任务更新失败");

        // 同步打卡团名称/简介，团队状态保持不变
        teamService.lambdaUpdate()
                .eq(Team::getId, task.getTeamId())
                .set(Team::getTeamName, taskName + "打卡团")
                .set(Team::getDescription, description)
                .update();
        return true;

    }

    /**
     * 打卡补卡请求校验
     * @param taskCheckinRequest
     * @param loginUser
     */
    private void checkRequest(TaskCheckinRequest taskCheckinRequest, User loginUser) {
        ThrowUtils.throwIf(taskCheckinRequest == null, ErrorCode.PARAMS_ERROR, "请求数据为空");
        ThrowUtils.throwIf(loginUser == null , ErrorCode.NOT_LOGIN_ERROR);
        ThrowUtils.throwIf(taskCheckinRequest.getTaskId() == null || taskCheckinRequest.getTaskId() <= 0, ErrorCode.PARAMS_ERROR, "任务id不合法");
    }

    /**
     * 校验打卡补卡是否能成功
     * @param taskCheckinRequest
     * @param loginUser
     * @param recordStatus
     * @return
     */
    private Long doCheckin(TaskCheckinRequest taskCheckinRequest, User loginUser, String recordStatus) {
        Long taskId = taskCheckinRequest.getTaskId();
        String photoUrl = taskCheckinRequest.getPhotoUrl();

        // 同一用户的打卡
        User dbUser = userService.lambdaQuery()
                .eq(User::getId, loginUser.getId())
                .last("FOR UPDATE")
                .one();
        ThrowUtils.throwIf(dbUser == null, ErrorCode.NOT_LOGIN_ERROR);


        //任务定义行必须存在且开放
        Task task = this.lambdaQuery()
                .eq(Task::getTaskId, taskId)
                .isNull(Task::getUserId)
                .one();
        ThrowUtils.throwIf(task == null, ErrorCode.NOT_FOUND_ERROR, "任务不存在");
        ThrowUtils.throwIf(!TaskStatusEnum.OPEN.getValue().equals(task.getTaskStatus()), ErrorCode.OPERATION_ERROR, "任务未开放，无法打卡");

        //打卡日期
        Date checkinDate = taskCheckinRequest.getCheckinDate();
        ThrowUtils.throwIf(checkinDate == null, ErrorCode.PARAMS_ERROR, "请选择打卡日期");
        //统一截成日期
        checkinDate = DateUtil.beginOfDay(checkinDate);

        Date today = DateUtil.beginOfDay(new Date());
        if ("repair".equals(recordStatus)) {
            //补卡今天之前、7天以内
            ThrowUtils.throwIf(!checkinDate.before(today), ErrorCode.PARAMS_ERROR, "只能补今天之前的卡");
            ThrowUtils.throwIf(checkinDate.before(DateUtil.offsetDay(today, -7)), ErrorCode.PARAMS_ERROR, "只能补 7 天内的卡");
        } else {
            //正常打卡必须是今天
            ThrowUtils.throwIf(!DateUtil.isSameDay(checkinDate, today), ErrorCode.PARAMS_ERROR, "正常打卡只能选今天");
        }

        //打卡日期必须在任务有效期内
        ThrowUtils.throwIf(task.getStartDate() != null && checkinDate.before(DateUtil.beginOfDay(task.getStartDate())), ErrorCode.OPERATION_ERROR, "任务尚未开始，无法打卡");
        ThrowUtils.throwIf(task.getEndDate() != null && checkinDate.after(DateUtil.beginOfDay(task.getEndDate())), ErrorCode.OPERATION_ERROR, "任务已结束，无法打卡");

        //必须是该打卡团的有效成员
        Long memberCount = teamMemberService.lambdaQuery()
                .eq(TeamMember::getTeamId, task.getTeamId())
                .eq(TeamMember::getUserId, loginUser.getId())
                .eq(TeamMember::getStatus, TeamMemberStatusEnum.ACTIVE.getValue())
                .in(TeamMember::getRole,
                        TeamMemberRoleEnum.OWNER.getValue(),
                        TeamMemberRoleEnum.WORKER.getValue())
                .count();
        ThrowUtils.throwIf(memberCount == null || memberCount <= 0, ErrorCode.NO_AUTH_ERROR, "你不是该打卡团成员，请先加入团队");

        //不能重复打卡
        Long existCount = this.lambdaQuery()
                .eq(Task::getTaskId, taskId)
                .eq(Task::getUserId, loginUser.getId())
                .eq(Task::getCheckinDate, checkinDate)
                .count();
        ThrowUtils.throwIf(existCount != null && existCount > 0, ErrorCode.OPERATION_ERROR, "今天已打卡，不能重复打卡");

        //还有正在进行的计时先去结束
        Long runningCount = studytimeService.lambdaQuery()
                .eq(Studytime::getUserId, loginUser.getId())
                .eq(Studytime::getTaskId, taskId)
                .eq(Studytime::getStatus, StudyTimeStatusEnum.RUNNING.getValue())
                .count();
        ThrowUtils.throwIf(runningCount != null && runningCount > 0, ErrorCode.OPERATION_ERROR, "请先关闭当前计时再打卡");

        //统计今天这个任务的已完成时长同一天多次学习相加
        Date nowTime = new Date();
        List<Studytime> todayTimeList = studytimeService.lambdaQuery()
                .eq(Studytime::getUserId, loginUser.getId())
                .eq(Studytime::getTaskId, taskId)
                .eq(Studytime::getStatus, StudyTimeStatusEnum.FINISHED.getValue())
                .between(Studytime::getStartTime, DateUtil.beginOfDay(nowTime), DateUtil.endOfDay(nowTime))
                .list();
        ThrowUtils.throwIf(todayTimeList.isEmpty(), ErrorCode.OPERATION_ERROR, "今天还没有完成的学习计时，无法打卡");

        int totalMinutes = todayTimeList
                .stream()
                .mapToInt(Studytime::getDuration)
                .sum();
        ThrowUtils.throwIf(totalMinutes < task.getRequireDuration(), ErrorCode.OPERATION_ERROR, "学习时长不足，无法打卡");

        //任务要求照片时必传，不要求可以不传
        if (task.getRequirePhoto() != null && task.getRequirePhoto() == 1) {
            ThrowUtils.throwIf(StrUtil.isBlank(photoUrl), ErrorCode.PARAMS_ERROR, "该任务打卡需要上传照片");
        }

        //插入打卡记录
        Task record = new Task();
        record.setTaskId(task.getTaskId());
        record.setTeamId(task.getTeamId());
        record.setCreatorUserId(task.getCreatorUserId());
        record.setTaskName(task.getTaskName());
        record.setTaskCategory(task.getTaskCategory());
        record.setDescription(task.getDescription());
        record.setRequireDuration(task.getRequireDuration());
        record.setRequirePhoto(task.getRequirePhoto());
        record.setStartDate(task.getStartDate());
        record.setEndDate(task.getEndDate());
        record.setTaskStatus(task.getTaskStatus());
        record.setTaskCreateTime(task.getTaskCreateTime());

        record.setUserId(loginUser.getId());
        record.setCheckinDate(checkinDate);
        record.setCheckinTime(new Date());
        record.setDuration(totalMinutes);
        record.setPhotoUrl(StrUtil.isBlank(photoUrl) ? null : photoUrl);
        record.setRecordStatus(recordStatus);
        record.setPoints(0);

        try {
            ThrowUtils.throwIf(!this.save(record), ErrorCode.OPERATION_ERROR, "打卡失败");
        } catch (DuplicateKeyException e) {
            throw new BusinessException(ErrorCode.OPERATION_ERROR, "今天已打卡，不能重复打卡");
        }

        // 积分结算
        int change;
        if ("normal".equals(recordStatus)) {
            //正常打卡
            change = pointRecordService.normalGivePoints(dbUser, record.getId());
        } else {
            //补卡
            change = pointRecordService.makeupPoints(dbUser, record.getId());
        }
        // 把本次积分变动写回打卡记录
        record.setPoints(change);
        boolean result = this.updateById(record);
        ThrowUtils.throwIf(!result,ErrorCode.OPERATION_ERROR,"数据库操作失败");
        return record.getId();
    }

    /**
     * 把已过结束日期的开放任务关闭
     */
    @Transactional(rollbackFor = Exception.class)
    public void closeExpiredTasks() {
        //查把符合条件的过期任务查出来
        List<Task> expiredTaskList = this.lambdaQuery()
                .isNull(Task::getUserId)
                .eq(Task::getTaskStatus, TaskStatusEnum.OPEN.getValue())
                .lt(Task::getEndDate, DateUtil.beginOfDay(new Date()))
                .list();

        //如果查出来没有过期的任务，直接结束，啥也不用干
        if (expiredTaskList.isEmpty()) {
            return;
        }

        //把查出来的任务ID、团队ID收集起来
        List<Long> taskIds = new ArrayList<>();
        Set<Long> teamIds = new HashSet<>();
        for (Task task : expiredTaskList) {
            taskIds.add(task.getId());
            if (task.getTeamId() != null) {
                teamIds.add(task.getTeamId());
            }
        }

        //根据收集到的 taskIds，批量把任务关了
        this.lambdaUpdate()
                .in(Task::getId, taskIds)
                .set(Task::getTaskStatus, TaskStatusEnum.CLOSE.getValue())
                .update();

        //根据收集到的 teamIds，批量把团队也关了
        if (!teamIds.isEmpty()) {
            teamService.lambdaUpdate()
                    .in(Team::getId, teamIds)
                    .set(Team::getStatus, TeamStatusEnum.CLOSED.getValue())
                    .update();
        }
    }
}




