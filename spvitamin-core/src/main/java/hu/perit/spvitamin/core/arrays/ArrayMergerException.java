package hu.perit.spvitamin.core.arrays;

import lombok.Getter;

import java.io.Serial;

@Getter
public class ArrayMergerException extends Exception
{
    @Serial
    private static final long serialVersionUID = 1L;

    public enum ErrorCode
    {
        ONE_OF_THE_ARRAYS_ARE_NULL,
        ARRAY_SIZE_MISMATCH,
        NULL_VALUE_IN_LEFT_ARRAY,
        NULL_VALUE_IN_RIGHT_ARRAY
    }

    private final ErrorCode errorCode;


    public ArrayMergerException(ErrorCode errorCode, String message)
    {
        super(message);
        this.errorCode = errorCode;
    }
}
