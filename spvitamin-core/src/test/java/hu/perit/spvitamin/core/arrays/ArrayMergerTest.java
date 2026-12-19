package hu.perit.spvitamin.core.arrays;

import org.apache.commons.lang3.StringUtils;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ArrayMergerTest
{
    // -------------------------------------------------------------------------
    // Normal merge
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldReturnPairedList_whenBothArraysHaveSameLength() throws ArrayMergerException
    {
        String[] left = {"a", "b", "c"};
        Integer[] right = {1, 2, 3};

        List<Pair<String, Integer>> result = ArrayMerger.merge(left, right, true);

        assertThat(result).containsExactly(
                new Pair<>("a", 1),
                new Pair<>("b", 2),
                new Pair<>("c", 3));
    }


    @Test
    void merge_shouldReturnEmptyList_whenBothArraysAreEmpty() throws ArrayMergerException
    {
        List<Pair<String, Integer>> result = ArrayMerger.merge(new String[]{}, new Integer[]{}, true);

        assertThat(result).isEmpty();
    }


    // -------------------------------------------------------------------------
    // Null arrays
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldThrow_whenLeftArrayIsNull()
    {
        assertThatThrownBy(() -> ArrayMerger.merge((String[]) null, new Integer[]{1, 2}, true))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.ONE_OF_THE_ARRAYS_ARE_NULL));
    }


    @Test
    void merge_shouldThrow_whenRightArrayIsNull()
    {
        assertThatThrownBy(() -> ArrayMerger.merge(new String[]{"a"}, (Integer[]) null, true))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.ONE_OF_THE_ARRAYS_ARE_NULL));
    }


    @Test
    void merge_shouldReturnEmptyList_whenBothArraysAreNull() throws ArrayMergerException
    {
        List<Pair<String, Integer>> result = ArrayMerger.merge((String[]) null, (Integer[]) null, true);

        assertThat(result).isEmpty();
    }


    // -------------------------------------------------------------------------
    // Length mismatch
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldThrow_whenArrayLengthsDiffer()
    {
        assertThatThrownBy(() -> ArrayMerger.merge(new String[]{"a", "b"}, new Integer[]{1}, true))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.ARRAY_SIZE_MISMATCH));
    }


    // -------------------------------------------------------------------------
    // nullsAllowed = true
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldIncludeNullElements_whenNullsAllowedIsTrue() throws ArrayMergerException
    {
        String[] left = {"a", null, "c"};
        Integer[] right = {1, null, 3};

        List<Pair<String, Integer>> result = ArrayMerger.merge(left, right, true);

        assertThat(result).containsExactly(
                new Pair<>("a", 1),
                new Pair<>(null, null),
                new Pair<>("c", 3));
    }


    @Test
    void merge_shouldIncludeAsymmetricNullElements_whenNullsAllowedIsTrue() throws ArrayMergerException
    {
        String[] left = {null, "b"};
        Integer[] right = {1, null};

        List<Pair<String, Integer>> result = ArrayMerger.merge(left, right, true);

        assertThat(result).containsExactly(
                new Pair<>(null, 1),
                new Pair<>("b", null));
    }


    // -------------------------------------------------------------------------
    // nullsAllowed = false
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldSkipPair_whenBothElementsNullAndNullsNotAllowed() throws ArrayMergerException
    {
        String[] left = {"a", null, "c"};
        Integer[] right = {1, null, 3};

        List<Pair<String, Integer>> result = ArrayMerger.merge(left, right, false);

        assertThat(result).containsExactly(
                new Pair<>("a", 1),
                new Pair<>("c", 3));
    }


    @Test
    void merge_shouldThrow_whenLeftElementIsNullAndNullsNotAllowed()
    {
        String[] left = {null, "b"};
        Integer[] right = {1, 2};

        assertThatThrownBy(() -> ArrayMerger.merge(left, right, false))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.NULL_VALUE_IN_LEFT_ARRAY));
    }


    @Test
    void merge_shouldThrow_whenRightElementIsNullAndNullsNotAllowed()
    {
        String[] left = {"a", "b"};
        Integer[] right = {null, 2};

        assertThatThrownBy(() -> ArrayMerger.merge(left, right, false))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.NULL_VALUE_IN_RIGHT_ARRAY));
    }


    // -------------------------------------------------------------------------
    // nullsAllowed = null  (BooleanUtils.isNotTrue => behaves like false)
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldSkipPair_whenBothElementsNullAndNullsAllowedIsNull() throws ArrayMergerException
    {
        String[] left = {"a", null};
        Integer[] right = {1, null};

        List<Pair<String, Integer>> result = ArrayMerger.merge(left, right, null);

        assertThat(result).containsExactly(new Pair<>("a", 1));
    }


    @Test
    void merge_shouldThrow_whenLeftElementIsNullAndNullsAllowedIsNull()
    {
        assertThatThrownBy(() -> ArrayMerger.merge(new String[]{null}, new Integer[]{1}, null))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.NULL_VALUE_IN_LEFT_ARRAY));
    }


    @Test
    void merge_shouldThrow_whenRightElementIsNullAndNullsAllowedIsNull()
    {
        assertThatThrownBy(() -> ArrayMerger.merge(new String[]{"a"}, new Integer[]{null}, null))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.NULL_VALUE_IN_RIGHT_ARRAY));
    }


    // -------------------------------------------------------------------------
    // Custom null predicate: empty string treated as null
    // -------------------------------------------------------------------------

    @Test
    void merge_shouldSkipPair_whenBothEmptyStringAndNullsNotAllowed() throws ArrayMergerException
    {
        String[] left = {"a", "", "c"};
        String[] right = {"x", "", "z"};

        List<Pair<String, String>> result = ArrayMerger.merge(left, right, false, StringUtils::isEmpty, StringUtils::isEmpty);

        assertThat(result).containsExactly(
                new Pair<>("a", "x"),
                new Pair<>("c", "z"));
    }


    @Test
    void merge_shouldThrow_whenLeftEmptyStringAndNullsNotAllowed()
    {
        String[] left = {"", "b"};
        String[] right = {"x", "y"};

        assertThatThrownBy(() -> ArrayMerger.merge(left, right, false, StringUtils::isEmpty, StringUtils::isEmpty))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.NULL_VALUE_IN_LEFT_ARRAY));
    }


    @Test
    void merge_shouldThrow_whenRightEmptyStringAndNullsNotAllowed()
    {
        String[] left = {"a", "b"};
        String[] right = {"", "y"};

        assertThatThrownBy(() -> ArrayMerger.merge(left, right, false, StringUtils::isEmpty, StringUtils::isEmpty))
                .isInstanceOf(ArrayMergerException.class)
                .satisfies(e -> assertThat(((ArrayMergerException) e).getErrorCode())
                        .isEqualTo(ArrayMergerException.ErrorCode.NULL_VALUE_IN_RIGHT_ARRAY));
    }


    @Test
    void merge_shouldIncludeEmptyString_whenNullsAllowedWithCustomPredicate() throws ArrayMergerException
    {
        String[] left = {"a", ""};
        String[] right = {"x", "y"};

        List<Pair<String, String>> result = ArrayMerger.merge(left, right, true, StringUtils::isEmpty, StringUtils::isEmpty);

        assertThat(result).containsExactly(
                new Pair<>("a", "x"),
                new Pair<>("", "y"));
    }
}
