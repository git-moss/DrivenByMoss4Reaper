// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.controller.utilities.communicationtest;

import de.mossgrabers.framework.controller.IControlSurface;
import de.mossgrabers.framework.controller.IControllerSetup;
import de.mossgrabers.reaper.communication.BackendExchange;
import de.mossgrabers.reaper.controller.AbstractControllerInstance;
import de.mossgrabers.reaper.framework.IniFiles;
import de.mossgrabers.reaper.framework.ReaperSetupFactory;
import de.mossgrabers.reaper.ui.WindowManager;
import de.mossgrabers.reaper.ui.utils.LogModel;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.Optional;


/**
 * The communication test instance. It is only available if the marker file is present in the resource
 * folder of Reaper, which is created by the test runner script.
 *
 * @author Jürgen Moßgraber
 */
public class CommunicationTestInstance extends AbstractControllerInstance<IControlSurface<CommunicationTestConfiguration>, CommunicationTestConfiguration>
{
    /** The controller definition instance. */
    public static final CommunicationTestDefinition CONTROLLER_DEFINITION = new CommunicationTestDefinition ();

    private static final String                     MARKER_FILE           = "DrivenByMoss4Reaper-CommunicationTest.txt";


    /**
     * Constructor.
     *
     * @param logModel The logging model
     * @param windowManager The window manager for the configuration dialog
     * @param sender The sender
     * @param iniFiles The INI configuration files
     */
    public CommunicationTestInstance (final LogModel logModel, final WindowManager windowManager, final BackendExchange sender, final IniFiles iniFiles)
    {
        super (CONTROLLER_DEFINITION, logModel, windowManager, sender, iniFiles);
    }


    /**
     * Get the folder for exchanging the commands and results with the test runner.
     *
     * @param iniFiles The INI configuration files
     * @return The folder, empty if the communication test is not enabled
     */
    public static Optional<Path> getExchangeFolder (final IniFiles iniFiles)
    {
        final String iniPath = iniFiles.getIniPath ();
        if (iniPath == null)
            return Optional.empty ();

        try
        {
            final Path marker = Path.of (iniPath, MARKER_FILE);
            if (!Files.isRegularFile (marker))
                return Optional.empty ();
            final Path folder = Path.of (Files.readString (marker).trim ());
            return folder.isAbsolute () && Files.isDirectory (folder) ? Optional.of (folder) : Optional.empty ();
        }
        catch (final IOException | InvalidPathException ex)
        {
            return Optional.empty ();
        }
    }


    /** {@inheritDoc} */
    @Override
    protected IControllerSetup<IControlSurface<CommunicationTestConfiguration>, CommunicationTestConfiguration> createControllerSetup (final ReaperSetupFactory setupFactory)
    {
        return new CommunicationTestSetup (this.host, setupFactory, this.globalSettingsUI, this.documentSettingsUI, getExchangeFolder (this.iniFiles));
    }
}
