package com.pfos.common.context;

import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Supplier;

public final class RequestContextHolder {
    private static final ThreadLocal<RequestContext> HOLDER = new ThreadLocal<>();

    private RequestContextHolder(){

    }

    public static void set(RequestContext context){
        if(context==null){
            HOLDER.remove();
        }
        else {
            HOLDER.set(context);
        }
    }

    public static Optional<RequestContext> get(){
        return Optional.ofNullable(HOLDER.get());
    }

    //removes RequestContext from current Head, remember to call in finally block
    public static void clear(){
        HOLDER.remove();
    }

    /**
     *
     * Returns the current thread's RequestContext or throws if none is bound
     * Useful in code paths that strictly require an active request context
     */
    public static RequestContext require(){
        RequestContext context = HOLDER.get();
        if(context==null){
            throw new IllegalStateException("No RequestContext bound to current thread");
        }
        return context;

    }

    public static void runWith(RequestContext context, Runnable task){
        Objects.requireNonNull(task, "task");
        RequestContext prev = HOLDER.get();
        set(context);
        try{
            task.run();
        }finally {
            set(prev);
        }
    }

    public static <T> T callWith(RequestContext context, Callable<T> task) throws Exception{
        Objects.requireNonNull(task, "task");
        RequestContext prev = HOLDER.get();
        set(context);
        try{
            return task.call();
        }finally {
            set(prev);
        }
    }

    /**
     * Captures the current thread's RequestContext and returns a Supplier that
     * propagates it onto whichever worker thread evaluates the supplier (e.g., CompletableFuture).
     */
    public static <T> Supplier<T> wrap(Supplier<T> supplier){
        Objects.requireNonNull(supplier,"supplier");
        RequestContext captured = HOLDER.get();
        return ()->{
            RequestContext prev = HOLDER.get();
            set(captured);
            try{
                return  supplier.get();
            }finally {
                set(prev);
            }
        };
    }

    /**
     * Captures the current thread's RequestContext and returns a Callable that
     * propagates it onto whichever worker thread executes the task (e.g., ExecutorService).
     */
    public static <T> Callable<T> wrap(Callable<T> task){
        Objects.requireNonNull(task,"task");
        RequestContext captured = HOLDER.get();
        return ()-> callWith(captured, task);
    }


}
