package org.clyze.doop.ptatoolkit.doop;

import org.apache.commons.logging.Log;
import org.apache.commons.logging.LogFactory;

import java.io.File;
import java.nio.file.Files;
import java.util.Iterator;
import java.util.List;
import java.io.*;

/**
 * A class that represents the database of Doop.
 *
 */
public class DataBase {

	protected Log logger;
	private final File dbDir;

	public DataBase(File dbDir) {
		this.logger = LogFactory.getLog(getClass());
		this.dbDir = dbDir;
	}

	/** Return the results of the give query. */
	public Iterator<List<String>> query(Query query) {
		File resultFile = getResultFile(query);
		QueryResultItr itr = new QueryResultItr(query, resultFile);
		if(!itr.hasNext()) System.err.println("WARNING: No result for query: " + query.name());
		return itr;
	}




    public boolean isTooLargeAFile(Query query, long limit) throws IOException {
        File file = getResultFile(query);
        long lines = 0;
        byte[] buffer = new byte[1024 * 1024]; // 1 MB buffer

        try (InputStream in = new BufferedInputStream(Files.newInputStream(file.toPath()), buffer.length)) {
            int n;
            while ((n = in.read(buffer)) != -1) {
                for (int i = 0; i < n; i++) {
                    if (buffer[i] == '\n') {
                        lines++;
                        if (lines > limit)
                            return true;
                    }
                }
            }
        }
        return false;
    }

	/**
	 * Get the result file according to given query.
	 * @param query
	 * @return
	 */
	private File getResultFile(Query query) {
		String queryName = query.name();
		File file = new File(getResultFilePath(queryName));
		if (!file.exists()) throw new RuntimeException("Result file not found for query: " + queryName);
		return file;
	}
	
	private String getResultFilePath(String queryName) {
		String fileName = String.format("%s.csv", queryName);
		return String.format("%s%s%s", dbDir.getAbsolutePath(), File.separator, fileName);
	}
}
