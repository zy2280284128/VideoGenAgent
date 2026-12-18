package com.videogenagent.workflow.dispatch;

/**
 * 任务下发网关：屏蔽“本地线程池”与“MQ 收发”两种执行后端。
 *
 * <p>上层（WorkflowService）只负责落任务记录并调用 {@link #dispatch}，
 * 不感知任务是在本机线程池执行还是经 MQ 投递到消费者执行。
 */
public interface TaskDispatchGateway {

    /** 下发任务；实现类决定本地异步执行还是投递 MQ。 */
    void dispatch(TaskMessage message);
}
