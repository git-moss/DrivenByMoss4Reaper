// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.controller.utilities.communicationtest;

import java.io.IOException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;


/**
 * Reads files with commands from a folder, executes them and writes a file with the results. A file
 * 'request-ID.txt' contains one command per line. The file 'response-ID.txt' contains one line for each
 * command, which is either 'OK', a tabulator and the result or 'ERROR', a tabulator and the error message.
 *
 * @author Jürgen Moßgraber
 */
public class CommandExchange
{
    private static final String      REQUEST_PREFIX  = "request-";
    private static final String      RESPONSE_PREFIX = "response-";

    private final Path               folder;
    private final CommandInterpreter interpreter;


    /**
     * Constructor.
     *
     * @param folder The folder which contains the files
     * @param interpreter Executes the commands
     */
    public CommandExchange (final Path folder, final CommandInterpreter interpreter)
    {
        this.folder = folder;
        this.interpreter = interpreter;
    }


    /**
     * Process all available requests.
     *
     * @throws IOException Could not read or write a file
     */
    public void process () throws IOException
    {
        final List<Path> requests = new ArrayList<> ();
        try (final DirectoryStream<Path> stream = Files.newDirectoryStream (this.folder, REQUEST_PREFIX + "*.txt"))
        {
            stream.forEach (requests::add);
        }
        Collections.sort (requests);

        for (final Path request: requests)
        {
            final List<String> commands = Files.readAllLines (request);
            Files.delete (request);

            final List<String> results = new ArrayList<> ();
            for (final String command: commands)
            {
                if (!command.isBlank ())
                    results.add (this.execute (command));
            }

            // The reader must never see a partly written file
            final String name = RESPONSE_PREFIX + request.getFileName ().toString ().substring (REQUEST_PREFIX.length ());
            final Path temp = this.folder.resolve (name + ".tmp");
            Files.write (temp, results);
            Files.move (temp, this.folder.resolve (name), StandardCopyOption.ATOMIC_MOVE);
        }
    }


    private String execute (final String command)
    {
        String status;
        String text;
        try
        {
            text = this.interpreter.execute (command);
            status = "OK";
        }
        catch (final RuntimeException ex)
        {
            text = ex.getMessage () == null ? ex.toString () : ex.getMessage ();
            status = "ERROR";
        }
        return status + "\t" + text.replace ('\n', ' ').replace ('\r', ' ');
    }
}
