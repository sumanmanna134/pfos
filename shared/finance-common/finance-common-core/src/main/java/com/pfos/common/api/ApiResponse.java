package com.pfos.common.api;

import java.util.List;

public record ApiResponse<T> (
    boolean success,
    T data,
    ApiMeta meta,
    ApiError error){

    public static <T> ApiResponse<T> ok(T data, ApiMeta meta){
        return new ApiResponse<>(true, data, meta, null);
    }

    public static <T> ApiResponse<T> error(ApiError error, ApiMeta meta){
        return new ApiResponse<>(false, null, meta, error);
    }



}
