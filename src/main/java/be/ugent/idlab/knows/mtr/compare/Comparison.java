package be.ugent.idlab.knows.mtr.compare;

/**
 * The result of comparing two datasets.
 *
 * @param equal whether the datasets are isomorphic
 * @param diff  a truncated description of the difference, empty when equal
 */
public record Comparison(boolean equal, String diff) {
    static final Comparison EQUAL = new Comparison(true, "");
}
