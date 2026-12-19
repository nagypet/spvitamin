package hu.perit.spvitamin.core.arrays;

import lombok.experimental.UtilityClass;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.BooleanUtils;

import java.text.MessageFormat;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Predicate;

/**
 * In SOAP services connected information is often provided as two arrays. This class provides methods to merge these arrays.
 */
@Slf4j
@UtilityClass
public class ArrayMerger
{
    public static final String NON_NULL = "non-null";
    public static final String NULL = "null";


    public <L, R> List<Pair<L, R>> merge(L[] left, R[] right, Boolean nullsAllowed) throws ArrayMergerException
    {
        return merge(left, right, nullsAllowed, Objects::isNull, Objects::isNull);
    }


    public <L, R> List<Pair<L, R>> merge(L[] left, R[] right, Boolean nullsAllowed, Predicate<L> isNullLeft, Predicate<R> isNullRight) throws ArrayMergerException
    {
        if (left == null && right == null)
        {
            return List.of();
        }

        if (left == null || right == null)
        {
            String errorMessage = MessageFormat.format("ArrayMerger.merge: null array provided (left={0}, right={1})",
                    left == null ? NULL : NON_NULL, right == null ? NULL : NON_NULL);
            throw new ArrayMergerException(ArrayMergerException.ErrorCode.ONE_OF_THE_ARRAYS_ARE_NULL, errorMessage);
        }

        if (left.length != right.length)
        {
            String errorMessage = MessageFormat.format("ArrayMerger.merge: array length mismatch (left.length={0}, right.length={1})", left.length, right.length);
            throw new ArrayMergerException(ArrayMergerException.ErrorCode.ARRAY_SIZE_MISMATCH, errorMessage);
        }

        List<Pair<L, R>> result = new ArrayList<>(left.length);
        for (int i = 0; i < left.length; i++)
        {
            boolean leftNull = isNullLeft.test(left[i]);
            boolean rightNull = isNullRight.test(right[i]);

            if (BooleanUtils.isNotTrue(nullsAllowed))
            {
                if (leftNull && rightNull)
                {
                    continue;
                }
                String errorMessage = MessageFormat.format("ArrayMerger.merge: null element at index {0} with nullsAllowed=false (left={1}, right={2})",
                        i, leftNull ? NULL : NON_NULL, rightNull ? NULL : NON_NULL);
                if (leftNull)
                {
                    throw new ArrayMergerException(ArrayMergerException.ErrorCode.NULL_VALUE_IN_LEFT_ARRAY, errorMessage);
                }
                if (rightNull)
                {
                    throw new ArrayMergerException(ArrayMergerException.ErrorCode.NULL_VALUE_IN_RIGHT_ARRAY, errorMessage);
                }
            }

            result.add(new Pair<>(left[i], right[i]));
        }
        return result;
    }
}
