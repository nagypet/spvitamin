package hu.perit.spvitamin.core.arrays;

import hu.perit.spvitamin.core.typehelpers.ListUtils;
import lombok.Data;
import lombok.Getter;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.StringJoiner;

/**
 * The problem: compare two large databases, containing a sorted text column. We are not allowed to change anything
 * in either database. The result should be printed containing the union of the databases, each line marked with:
 * EQUAL, MISSING and SURPLUS.
 * <p>
 * With this class we can iterate through the databases, fetching e.g. 200 records from the beginning. The batches
 * will be put into ArrayComparator. By calling the method compare() the two lists will be compared, similar to a
 * file comparison.
 * <p>
 * Important to note, that some records may be omitted in the result set, if we cannot decide, if the record is missing
 * in the other database, since the missing values may come in the next batch.
 * <p>
 * Example: consider the following inputs. The value "a10" will be omitted since we can not be sure, that "a10" is really
 * missing in the "A" database.
 * <p>
 * A: [a01, a02, a03, a04, a05, a06]
 * B: [a01, a03, a10]
 * +-----+-----+
 * | A   | B   |
 * +-----+-----+
 * | a01 | a01 |
 * | a02 |     |
 * | a03 | a03 |
 * | a04 |     |
 * | a05 |     |
 * | a06 |     |
 * +-----+-----+
 * | a06 | a03 | <= next iteration from these values
 * +-----+-----+
 * <p>
 * A: [a07, a08, a09, a10, a11]
 * B: [a12, a13]
 * +-----+-----+
 * | A   | B   |
 * +-----+-----+
 * | a07 |     |
 * | a08 |     |
 * | a09 |     |
 * | a10 |     |
 * | a11 |     |
 * +-----+-----+
 * | a11 |     | <= next iteration from these values
 * +-----+-----+
 * <p>
 * A: [a12, a15, a16, a17, a18]
 * B: [a12, a13, a14]
 * +-----+-----+
 * | A   | B   |
 * +-----+-----+
 * | a12 | a12 |
 * |     | a13 |
 * |     | a14 |
 * +-----+-----+
 * | a12 | a14 | <= next iteration from these values
 * +-----+-----+
 */

@Slf4j
public class ArrayComparator
{
    public enum CompareResult
    {
        LESS,
        GREATER,
        EQUAL,
        NOT_SURE
    }

    @Data
    public static class Result
    {
        public enum Type
        {
            EQUAL,
            MISSING,
            SURPLUS,
            EMPTY
        }

        private final String a;
        private final String b;


        public Type getType()
        {
            if (isEqual())
            {
                return Type.EQUAL;
            }
            if (isEmpty())
            {
                return Type.EMPTY;
            }
            return this.a == null ? Type.SURPLUS : Type.MISSING;
        }


        public boolean isEqual()
        {
            return this.a != null && this.b != null;
        }


        public boolean isEmpty()
        {
            return this.a == null && this.b == null;
        }


        public String getNonNullValue()
        {
            if (this.a != null)
            {
                return this.a;
            }

            return this.b;
        }


        public String print(int width)
        {
            return "| " + valueToString(a, width) + " | " + valueToString(b, width) + " |";
        }


        public static String printLine(int width)
        {
            return "+-" + valueToString("-", width, '-') + "-+-" + valueToString("-", width, '-') + "-+";
        }


        public static String printHeader(String aHeader, String bHeader, int width)
        {
            Result temp = new Result(aHeader, bHeader);
            return temp.print(width);
        }


        private static String valueToString(String value, int width)
        {
            return valueToString(value, width, ' ');
        }


        private static String valueToString(String value, int width, char padChar)
        {
            return StringUtils.rightPad(Objects.requireNonNullElse(value, " "), width, padChar);
        }
    }

    private static final Comparator<String> NULL_SAFE_STRING_COMPARATOR = Comparator.nullsLast(Comparator.naturalOrder());

    private final boolean listComplete;

    private List<String> sortedInputA;
    private List<String> sortedInputB;
    @Getter
    private String lastA;
    @Getter
    private String lastB;

    @Getter
    private final List<Result> result = new ArrayList<>();


    public ArrayComparator()
    {
        this.listComplete = false;
    }


    public ArrayComparator(boolean listComplete)
    {
        this.listComplete = listComplete;
    }


    public void compare(Collection<String> iA, Collection<String> iB)
    {
        this.sortedInputA = new ArrayList<>(iA.stream().map(i -> i == null ? "" : i).toList());
        this.sortedInputB = new ArrayList<>(iB.stream().map(i -> i == null ? "" : i).toList());
        this.sortedInputA.sort(String::compareTo);
        this.sortedInputB.sort(String::compareTo);

        int a = 0;
        int b = 0;
        while (true)
        {
            if (a >= sortedInputA.size() && b >= sortedInputB.size())
            {
                return;
            }

            CompareResult comparison = compare(a, b);
            if (comparison == CompareResult.LESS)
            {
                this.lastA = sortedInputA.get(a);
                this.result.add(new Result(this.lastA, null));
                a++;
            }
            else if (comparison == CompareResult.GREATER)
            {
                this.lastB = sortedInputB.get(b);
                this.result.add(new Result(null, this.lastB));
                b++;
            }
            else if (comparison == CompareResult.EQUAL)
            {
                this.lastA = sortedInputA.get(a);
                this.lastB = sortedInputB.get(b);
                this.result.add(new Result(this.lastA, this.lastB));
                a++;
                b++;
            }
            else
            {
                // NOT_SURE: we do not use this values in the result
                a++;
                b++;
            }
        }
    }


    public List<String> getMatchingItems()
    {
        return this.result.stream().filter(Result::isEqual).map(Result::getNonNullValue).toList();
    }


    public long getCountMatching()
    {
        return this.result.stream().filter(Result::isEqual).count();
    }


    public List<String> getMissingItems()
    {
        return this.result.stream().filter(i -> i.getB() == null).map(Result::getNonNullValue).toList();
    }


    public long getCountMissing()
    {
        return this.result.stream().filter(i -> i.getB() == null).count();
    }


    public List<String> getSurplusItems()
    {
        return this.result.stream().filter(i -> i.getA() == null).map(Result::getNonNullValue).toList();
    }


    public long getCountSurplus()
    {
        return this.result.stream().filter(i -> i.getA() == null).count();
    }


    private CompareResult compare(int a, int b)
    {
        String vA = getA(a);
        String vB = getB(b);
        int comparison = NULL_SAFE_STRING_COMPARATOR.compare(vA, vB);

        if (comparison < 0)
        {
            // A is less than B
            // Check, if there is bigger in B, otherwise NOT_SURE
            String vBLast = ListUtils.last(this.sortedInputB);
            return this.listComplete || isBBiggerThanA(vA, vBLast) ? CompareResult.LESS : CompareResult.NOT_SURE;
        }
        else if (comparison > 0)
        {
            // B is less than A
            // Check, if there is bigger in A, otherwise NOT_SURE
            String vALast = ListUtils.last(this.sortedInputA);
            return this.listComplete || isBBiggerThanA(vB, vALast) ? CompareResult.GREATER : CompareResult.NOT_SURE;
        }

        return CompareResult.EQUAL;
    }


    private boolean isBBiggerThanA(String a, String b)
    {
        int compare = NULL_SAFE_STRING_COMPARATOR.compare(a, b);
        return compare < 0;
    }


    private String getA(int index)
    {
        if (index >= this.sortedInputA.size())
        {
            return null;
        }

        return this.sortedInputA.get(index);
    }


    private String getB(int index)
    {
        if (index >= this.sortedInputB.size())
        {
            return null;
        }

        return this.sortedInputB.get(index);
    }


    public String dump(int width)
    {
        StringJoiner sj = new StringJoiner("\n");
        sj.add("");
        sj.add("A: " + this.sortedInputA);
        sj.add("B: " + this.sortedInputB);
        sj.add(Result.printLine(width));
        sj.add(Result.printHeader("A", "B", width));
        sj.add(Result.printLine(width));
        for (Result res : this.result)
        {
            sj.add(res.print(width));
        }
        sj.add(Result.printLine(width));
        sj.add(Result.printHeader(this.lastA, this.lastB, width) + " <= next iteration from these values");
        sj.add(Result.printLine(width));
        return sj.toString();
    }
}
