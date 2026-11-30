package com.termux.shared.termux.shell.command.environment

import android.content.Context
import com.termux.shared.errors.Error
import com.termux.shared.file.FileUtils
import com.termux.shared.logger.Logger
import com.termux.shared.shell.command.environment.AndroidShellEnvironment
import com.termux.shared.shell.command.environment.ShellEnvironmentUtils
import com.termux.shared.termux.TermuxBootstrap
import com.termux.shared.termux.TermuxConstants
import com.termux.shared.termux.shell.TermuxShellUtils
import java.nio.charset.Charset

/**
 * Environment for Termux.
 */
open class TermuxShellEnvironment : AndroidShellEnvironment() {

    init {
        shellCommandShellEnvironment = TermuxShellCommandShellEnvironment()
    }

    /** Get shell environment for Termux. */
    override fun getEnvironment(currentPackageContext: Context, isFailSafe: Boolean): HashMap<String, String> {
        // Termux environment builds upon the Android environment
        val environment = super.getEnvironment(currentPackageContext, isFailSafe)

        TermuxAppShellEnvironment.getEnvironment(currentPackageContext)?.let {
            environment.putAll(it)
        }

        TermuxAPIShellEnvironment.getEnvironment(currentPackageContext)?.let {
            environment.putAll(it)
        }

        environment[ENV_HOME] = TermuxConstants.TERMUX_HOME_DIR_PATH
        environment[ENV_PREFIX] = TermuxConstants.TERMUX_PREFIX_DIR_PATH

        // The prompt.
        //
        // Set here, in the environment handed to every session, rather than only in the login script.
        // The login script is written once, when the bootstrap is unpacked, so a correction made to it
        // after that never reaches an installation that already exists — which is exactly what happened
        // with this prompt: the fix shipped, but only took effect on a fresh install, and every existing
        // install kept showing bash's compiled-in `bash-5.x$`.
        //
        // PROMPT_COMMAND rather than PS1, and that is the whole subtlety. An exported PS1 does *not*
        // survive: bash resets PS1 when it starts an interactive shell as a login shell (argv[0] starts
        // with `-`, which is exactly how the login script execs it), so the value from this environment
        // was discarded and the compiled-in default shown instead. PROMPT_COMMAND *is* inherited, and
        // it runs before every prompt, so re-assigning PS1 from it takes effect — including on the very
        // first prompt, which is the one the user actually looks at.
        //
        // `\w` is bash's own idea of the working directory and shortens $HOME to `~`; PROMPT_DIRTRIM
        // then collapses deep paths to `~/a/…/z` so a long checkout cannot push the cursor off the line.
        environment[ENV_PROMPT_COMMAND] = ENV_PROMPT_COMMAND_VALUE
        environment[ENV_PROMPT_DIRTRIM] = ENV_PROMPT_DIRTRIM_VALUE

        // If failsafe is not enabled, then we keep default PATH and TMPDIR so that system binaries can be used
        if (!isFailSafe) {
            environment[ENV_TMPDIR] = TermuxConstants.TERMUX_TMP_PREFIX_DIR_PATH
            if (TermuxBootstrap.isAppPackageVariantAPTAndroid5()) {
                // Termux in android 5/6 era shipped busybox binaries in applets directory
                environment[ENV_PATH] = "${TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH}:${TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH}/applets"
                environment[ENV_LD_LIBRARY_PATH] = TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH
            } else {
                // Termux binaries on Android 7+ normally rely on DT_RUNPATH, but upstream binaries
                // have RUNPATH hardcoded to /data/data/com.termux/files/usr/lib which doesn't work
                // for our com.termux package. Setting LD_LIBRARY_PATH overrides RUNPATH.
                environment[ENV_PATH] = TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH
                environment[ENV_LD_LIBRARY_PATH] = TermuxConstants.TERMUX_LIB_PREFIX_DIR_PATH
            }
            
            // dpkg and apt have hardcoded paths to /data/data/com.termux compiled into their
            // ELF binaries. We can't modify ELF binaries without corrupting them, so we use
            // environment variables to override the paths at runtime.
            // DPKG_ADMINDIR: where dpkg stores its database (status, available, etc.)
            // DPKG_DATADIR: where dpkg data files are stored
            environment[ENV_DPKG_ADMINDIR] = "${TermuxConstants.TERMUX_PREFIX_DIR_PATH}/var/lib/dpkg"
            environment[ENV_DPKG_DATADIR] = "${TermuxConstants.TERMUX_PREFIX_DIR_PATH}/share/dpkg"
            
            // TERMINFO: path to terminal capability database (required for clear, tput, ncurses apps)
            environment[ENV_TERMINFO] = "${TermuxConstants.TERMUX_PREFIX_DIR_PATH}/share/terminfo"
            
            // SSL/TLS certificate bundle paths for curl, wget, and other SSL-enabled apps
            // This enables HTTPS connections to work properly (package mirrors, etc.)
            val caCertPath = "${TermuxConstants.TERMUX_PREFIX_DIR_PATH}/etc/tls/cert.pem"
            environment[ENV_SSL_CERT_FILE] = caCertPath
            environment[ENV_CURL_CA_BUNDLE] = caCertPath
        }

        return environment
    }

    override fun getDefaultWorkingDirectoryPath(): String {
        return TermuxConstants.TERMUX_HOME_DIR_PATH
    }

    override fun getDefaultBinPath(): String {
        return TermuxConstants.TERMUX_BIN_PREFIX_DIR_PATH
    }

    override fun setupShellCommandArguments(executable: String, arguments: Array<String>?): Array<String> {
        return TermuxShellUtils.setupShellCommandArguments(executable, arguments)
    }

    companion object {
        private const val LOG_TAG = "TermuxShellEnvironment"

        /** Environment variable for the termux [TermuxConstants.TERMUX_PREFIX_DIR_PATH]. */
        const val ENV_PREFIX = "PREFIX"

        /** Environment variable holding a command that bash runs before printing each prompt. */
        const val ENV_PROMPT_COMMAND = "PROMPT_COMMAND"

        /** Environment variable controlling how many trailing path components the prompt keeps. */
        const val ENV_PROMPT_DIRTRIM = "PROMPT_DIRTRIM"

        /**
         * Re-assigns PS1 from `PROMPT_COMMAND`.
         *
         * Not an exported PS1 directly: bash discards an inherited PS1 when it starts as a login shell,
         * which is how the login script execs it. PROMPT_COMMAND survives that, and runs before each
         * prompt, so the assignment lands — on the first prompt as well as later ones.
         *
         * Single-quoted inside the double-quoted shell command so the `\w` reaches bash as a prompt
         * escape rather than being expanded by the outer shell.
         */
        const val ENV_PROMPT_COMMAND_VALUE = "PS1='\\w \$ '"

        /** Keep two trailing components, so `~/src/app/lib/x` reads `~/…/lib/x`. */
        const val ENV_PROMPT_DIRTRIM_VALUE = "2"
        
        /** Environment variable for dpkg administrative directory (database location). */
        const val ENV_DPKG_ADMINDIR = "DPKG_ADMINDIR"
        
        /** Environment variable for dpkg data directory. */
        const val ENV_DPKG_DATADIR = "DPKG_DATADIR"
        
        /** Environment variable for terminal info database location. */
        const val ENV_TERMINFO = "TERMINFO"
        
        /** Environment variable for SSL certificate bundle (used by curl, wget, openssl). */
        const val ENV_SSL_CERT_FILE = "SSL_CERT_FILE"
        
        /** Environment variable for curl CA bundle path. */
        const val ENV_CURL_CA_BUNDLE = "CURL_CA_BUNDLE"

        /** Init [TermuxShellEnvironment] constants and caches. */
        @JvmStatic
        @Synchronized
        fun init(currentPackageContext: Context) {
            TermuxAppShellEnvironment.setTermuxAppEnvironment(currentPackageContext)
        }

        /** Write environment to file. */
        @JvmStatic
        @Synchronized
        fun writeEnvironmentToFile(currentPackageContext: Context) {
            val environmentMap = TermuxShellEnvironment().getEnvironment(currentPackageContext, false)
            val environmentString = ShellEnvironmentUtils.convertEnvironmentToDotEnvFile(environmentMap)

            // Write environment string to temp file and then move to final location since otherwise
            // writing may happen while file is being sourced/read
            var error: Error? = FileUtils.writeTextToFile(
                "termux.env.tmp", TermuxConstants.TERMUX_ENV_TEMP_FILE_PATH,
                Charset.defaultCharset(), environmentString, false
            )
            if (error != null) {
                Logger.logErrorExtended(LOG_TAG, error.toString())
                return
            }

            error = FileUtils.moveRegularFile(
                "termux.env.tmp", TermuxConstants.TERMUX_ENV_TEMP_FILE_PATH,
                TermuxConstants.TERMUX_ENV_FILE_PATH, true
            )
            if (error != null) {
                Logger.logErrorExtended(LOG_TAG, error.toString())
            }
        }
    }
}
