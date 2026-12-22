// Written by Jürgen Moßgraber - mossgrabers.de
// (c) 2017-2026
// Licensed under LGPLv3 - http://www.gnu.org/licenses/lgpl-3.0.txt

package de.mossgrabers.reaper.controller.utilities.communicationtest;

import de.mossgrabers.framework.daw.clip.NotePosition;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;


/**
 * Executes a chain of method calls, e.g. 'model.getTrackBank().getItem(1).setName("Test")'.
 * Supported arguments are numbers, true, false, null, strings in double quotes, the names of
 * enumeration constants and note positions as 'pos(channel,step,note)'. Optional results are
 * unwrapped.
 *
 * @author Jürgen Moßgraber
 */
public class CommandInterpreter
{
    private static final Pattern      TOKEN_PATTERN = Pattern.compile ("\\s*(?:(\"(?:[^\"\\\\]|\\\\.)*\")|(-?\\d+(?:\\.\\d+)?(?:[eE][-+]?\\d+)?)|(\\w+)|([().,]))\\s*");

    private final Map<String, Object> roots;

    /**
     * The name of an enumeration constant.
     * 
     * @param name The name of the constant
     */
    private record Constant (String name)
    {
        // Intentionally empty
    }

    /**
     * Constructor.
     *
     * @param roots The objects on which methods can be called
     */
    public CommandInterpreter (final Map<String, Object> roots)
    {
        this.roots = roots;
    }


    /**
     * Execute a command.
     *
     * @param command The command
     * @return The result as text
     */
    public String execute (final String command)
    {
        final List<String> tokens = tokenize (command);
        Object object = this.roots.get (tokens.get (0));
        if (object == null)
            throw new IllegalArgumentException ("Unknown object: " + tokens.get (0));

        int pos = 1;
        while (pos < tokens.size ())
        {
            expect (tokens, pos, ".");
            final String name = get (tokens, pos + 1);
            expect (tokens, pos + 2, "(");
            pos += 3;

            final List<Object> arguments = new ArrayList<> ();
            while (!")".equals (get (tokens, pos)))
            {
                if (!arguments.isEmpty ())
                {
                    expect (tokens, pos, ",");
                    pos++;
                }
                if ("pos".equals (get (tokens, pos)))
                {
                    arguments.add (new NotePosition (Integer.parseInt (get (tokens, pos + 2)), Integer.parseInt (get (tokens, pos + 4)), Integer.parseInt (get (tokens, pos + 6))));
                    expect (tokens, pos + 7, ")");
                    pos += 8;
                }
                else
                {
                    arguments.add (parseLiteral (get (tokens, pos)));
                    pos++;
                }
            }
            pos++;

            if (object == null)
                throw new IllegalArgumentException ("Cannot call '" + name + "' on null.");
            object = invoke (object, name, arguments);
            if (object instanceof final Optional<?> optional)
                object = optional.orElse (null);
        }
        return String.valueOf (object);
    }


    private static Object invoke (final Object object, final String name, final List<Object> arguments)
    {
        Method bestMethod = null;
        Object [] bestArguments = null;
        int bestScore = -1;

        for (final Method method: object.getClass ().getMethods ())
        {
            if (!method.getName ().equals (name) || method.getParameterCount () != arguments.size () || method.isBridge ())
                continue;

            final Class<?> [] types = method.getParameterTypes ();
            final Object [] converted = new Object [types.length];
            int score = 0;
            for (int i = 0; i < types.length && score >= 0; i++)
            {
                final Object argument = arguments.get (i);
                converted[i] = convert (argument, types[i]);
                if (converted[i] == null && argument != null)
                    score = -1;
                else if (argument instanceof Integer == (types[i] == int.class))
                    // Prefer the method with the matching number type
                    score++;
            }

            if (score > bestScore)
            {
                bestScore = score;
                bestMethod = method;
                bestArguments = converted;
            }
        }

        if (bestMethod == null)
            throw new IllegalArgumentException ("No matching method '" + name + "' in " + object.getClass ().getSimpleName ());

        try
        {
            // Necessary for public methods of anonymous classes
            bestMethod.setAccessible (true);
            return bestMethod.invoke (object, bestArguments);
        }
        catch (final InvocationTargetException ex)
        {
            throw new IllegalStateException (name + ": " + ex.getCause (), ex);
        }
        catch (final IllegalAccessException ex)
        {
            throw new IllegalStateException (ex);
        }
    }


    private static Object convert (final Object argument, final Class<?> type)
    {
        if (argument == null)
            return null;
        if (type.isInstance (argument))
            return argument;
        if (type == boolean.class && argument instanceof Boolean)
            return argument;

        if (argument instanceof final Number number)
        {
            if (type == double.class)
                return Double.valueOf (number.doubleValue ());
            if (type == int.class && argument instanceof Integer)
                return argument;
            if (type == long.class && argument instanceof Integer)
                return Long.valueOf (number.longValue ());
            return null;
        }

        if (argument instanceof final Constant constant && type.isEnum ())
        {
            for (final Object value: type.getEnumConstants ())
            {
                if (((Enum<?>) value).name ().equals (constant.name ()))
                    return value;
            }
        }
        return null;
    }


    private static Object parseLiteral (final String token)
    {
        if (token.startsWith ("\""))
            return token.substring (1, token.length () - 1).replaceAll ("\\\\(.)", "$1");

        switch (token)
        {
            case "true":
                return Boolean.TRUE;
            case "false":
                return Boolean.FALSE;
            case "null":
                return null;
            default:
                break;
        }

        final char first = token.charAt (0);
        if (first != '-' && !Character.isDigit (first))
            return new Constant (token);
        if (token.matches ("-?\\d+"))
            return Integer.valueOf (token);
        return Double.valueOf (token);
    }


    private static List<String> tokenize (final String command)
    {
        final List<String> tokens = new ArrayList<> ();
        final Matcher matcher = TOKEN_PATTERN.matcher (command);
        int end = 0;
        while (end < command.length () && matcher.find (end) && matcher.start () == end)
        {
            tokens.add (matcher.group ().trim ());
            end = matcher.end ();
        }
        if (tokens.isEmpty () || end < command.length ())
            throw new IllegalArgumentException ("Syntax error at position " + end + ": " + command);
        return tokens;
    }


    private static String get (final List<String> tokens, final int pos)
    {
        if (pos >= tokens.size ())
            throw new IllegalArgumentException ("Unexpected end of command.");
        return tokens.get (pos);
    }


    private static void expect (final List<String> tokens, final int pos, final String expected)
    {
        final String token = get (tokens, pos);
        if (!expected.equals (token))
            throw new IllegalArgumentException ("Expected '" + expected + "' but found '" + token + "'.");
    }
}
