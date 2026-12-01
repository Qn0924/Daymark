package com.nan.daymarkbackend.controller;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.nan.daymarkbackend.annotation.AuthCheck;
import com.nan.daymarkbackend.common.BaseResponse;
import com.nan.daymarkbackend.common.PageRequest;
import com.nan.daymarkbackend.common.ResultUtils;
import com.nan.daymarkbackend.constant.UserConstant;
import com.nan.daymarkbackend.exception.ErrorCode;
import com.nan.daymarkbackend.exception.ThrowUtils;
import com.nan.daymarkbackend.model.dto.task.*;
import com.nan.daymarkbackend.model.entity.Task;
import com.nan.daymarkbackend.model.entity.User;
import com.nan.daymarkbackend.model.enums.TaskStatusEnum;
import com.nan.daymarkbackend.model.vo.TaskStudySumVO;
import com.nan.daymarkbackend.service.TaskService;
import com.nan.daymarkbackend.service.UserService;
import org.springframework.web.bind.annotation.*;

import javax.annotation.Resource;
import javax.servlet.http.HttpServletRequest;
import java.util.List;

@RestController
@RequestMapping("/task")
public class TaskController {

    @Resource
    private UserService userService;

    @Resource
    private TaskService taskService;

    /**
     * 添加任务
     * @param taskAddRequest
     * @param request
     * @return
     */
    @PostMapping("/add")
    public BaseResponse<Long> addTask(@RequestBody TaskAddRequest taskAddRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(taskAddRequest==null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        Long taskId = taskService.addTask(taskAddRequest, loginUser);
        return ResultUtils.success(taskId);
    }

    /**
     * 审核任务（仅管理员）
     */
    @PostMapping("/audit")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Boolean> auditTask(@RequestBody TaskAuditRequest taskAuditRequest,HttpServletRequest request) {
        ThrowUtils.throwIf(taskAuditRequest == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(taskService.auditTask(taskAuditRequest, loginUser));
    }

    /**
     * 待审核任务分页列表（仅管理员）
     */
    @PostMapping("/audit/list/page")
    @AuthCheck(mustRole = UserConstant.ADMIN_ROLE)
    public BaseResponse<Page<Task>> listPendingTask(@RequestBody PageRequest pageRequest) {
        ThrowUtils.throwIf(pageRequest == null, ErrorCode.PARAMS_ERROR);
        Page<Task> page = taskService.page(
                new Page<>(pageRequest.getCurrent(), pageRequest.getPageSize()),
                new LambdaQueryWrapper<Task>()
                        .isNull(Task::getUserId)
                        .eq(Task::getTaskStatus, TaskStatusEnum.PENDING.getValue())
                        .orderByAsc(Task::getTaskCreateTime));
        return ResultUtils.success(page);
    }

//    /**
//     * 重新提交任务
//     */
//    @PostMapping("/resubmit")
//    public BaseResponse<Boolean> resubmitTask(@RequestBody TaskResubmitRequest taskResubmitRequest, HttpServletRequest request) {
//        ThrowUtils.throwIf(taskResubmitRequest == null, ErrorCode.PARAMS_ERROR);
//        User loginUser = userService.getLoginUser(request);
//        return ResultUtils.success(taskService.resubmitTask(taskResubmitRequest, loginUser));
//    }

    /**
     * 编辑任务
     * @param taskEditRequest
     * @param request
     * @return
     */
    @PostMapping("/edit")
    public BaseResponse<Boolean> editTask(@RequestBody TaskResubmitRequest taskEditRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(taskEditRequest == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(taskService.editTask(taskEditRequest, loginUser));
    }

    /**
     * 我创建的任务接口
     * @param taskQueryRequest
     * @param request
     * @return
     */
    @PostMapping("/my/list/page")
    public BaseResponse<Page<Task>> listMyTask(@RequestBody TaskQueryRequest taskQueryRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(taskQueryRequest==null,ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(taskService.listMyTask(taskQueryRequest, loginUser));
    }

    /**
     * 展示任务接口
     * @param taskQueryRequest
     * @param request
     * @return
     */
    @PostMapping("/list/page")
    public BaseResponse<Page<Task>> listTaskByPage(@RequestBody TaskQueryRequest taskQueryRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(taskQueryRequest==null,ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(request);
        return ResultUtils.success(taskService.listTaskByPage(taskQueryRequest,loginUser));
    }

    /**
     * 正常打卡
     * @param taskCheckinRequest
     * @param request
     * @return
     */
    @PostMapping("/checkin")
    public BaseResponse<Long> checkin(@RequestBody TaskCheckinRequest taskCheckinRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(taskCheckinRequest == null, ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(taskService.checkin(taskCheckinRequest, userService.getLoginUser(request)));
    }

    /**
     * 补卡
     * @param taskCheckinRequest
     * @param request
     * @return
     */
    @PostMapping("/makeup")
    public BaseResponse<Long> makeup(@RequestBody TaskCheckinRequest taskCheckinRequest, HttpServletRequest request) {
        ThrowUtils.throwIf(taskCheckinRequest == null, ErrorCode.PARAMS_ERROR);
        return ResultUtils.success(taskService.makeup(taskCheckinRequest, userService.getLoginUser(request)));
    }

    /**
     * 打卡日历
     * @param taskCheckinCalendarRequest
     * @param httpServletRequest
     * @return
     */
    @PostMapping("/checkin/calendar")
    public BaseResponse<List<Task>> checkinCalendar(@RequestBody TaskCheckinCalendarRequest taskCheckinCalendarRequest, HttpServletRequest httpServletRequest) {
        ThrowUtils.throwIf(taskCheckinCalendarRequest == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(httpServletRequest);
        return ResultUtils.success(taskService.listCheckinCalendar(taskCheckinCalendarRequest, loginUser));
    }

    /**
     * 删除任务
     * @param taskDeleteRequest
     * @param httpRequest
     * @return
     */
    @PostMapping("/delete")
    public BaseResponse<Boolean> deleteTask(@RequestBody TaskDeleteRequest taskDeleteRequest, HttpServletRequest httpRequest) {
        ThrowUtils.throwIf(taskDeleteRequest == null, ErrorCode.PARAMS_ERROR);
        User loginUser = userService.getLoginUser(httpRequest);
        return ResultUtils.success(taskService.deleteTask(taskDeleteRequest, loginUser));
    }

    /**
     * 我每个任务的累计专注时长
     * @param httpRequest
     * @return
     */
    @GetMapping("/study/sum")
    public BaseResponse<List<TaskStudySumVO>> listMyTaskStudySum(HttpServletRequest httpRequest) {
        User loginUser = userService.getLoginUser(httpRequest);
        return ResultUtils.success(taskService.listMyTaskStudySum(loginUser));
    }

}
