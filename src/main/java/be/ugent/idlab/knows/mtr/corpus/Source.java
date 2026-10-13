package be.ugent.idlab.knows.mtr.corpus;

/**
 * Where a corpus comes from.
 *
 * @param repo   the repository URL
 * @param commit the pinned commit
 * @param path   the folder of the cases within the repository
 */
public record Source(String repo, String commit, String path) {
}
