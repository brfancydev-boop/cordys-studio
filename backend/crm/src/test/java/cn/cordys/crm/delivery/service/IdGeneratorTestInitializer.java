package cn.cordys.crm.delivery.service;

import cn.cordys.common.uid.IDGenerator;
import cn.cordys.common.uid.impl.DefaultUidGenerator;
import cn.cordys.common.uid.worker.WorkerIdAssigner;
import cn.cordys.common.util.CommonBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 测试辅助：在静态 mock {@link IDGenerator} 之前确保其静态初始化器拿到可用的默认生成器，
 * 避免在无 Spring 上下文的单测中首次加载该类时把 {@code DEFAULT_UID_GENERATOR} 固化为 null，
 * 进而污染同 JVM 后续依赖真实 ID 生成的测试。
 */
final class IdGeneratorTestInitializer {

    private IdGeneratorTestInitializer() {
    }

    static void ensureInitialized() {
        ApplicationContext context = mock(ApplicationContext.class);
        DefaultUidGenerator generator = new DefaultUidGenerator();
        ReflectionTestUtils.setField(generator, "workerIdAssigner", (WorkerIdAssigner) () -> 1L);
        generator.init();
        when(context.getBean(DefaultUidGenerator.class)).thenReturn(generator);
        ApplicationContext previous = (ApplicationContext) ReflectionTestUtils.getField(CommonBeanFactory.class,
                "context");
        try {
            new CommonBeanFactory().setApplicationContext(context);
            try {
                IDGenerator.nextStr();
            } catch (NullPointerException ignored) {
                // 类已在本 JVM 中被无上下文初始化过，无法恢复；调用方仍可通过静态 mock 正常测试
            }
        } finally {
            new CommonBeanFactory().setApplicationContext(previous);
        }
    }
}
