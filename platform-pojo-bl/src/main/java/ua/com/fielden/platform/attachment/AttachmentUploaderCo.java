package ua.com.fielden.platform.attachment;

import com.google.common.collect.ImmutableSet;
import ua.com.fielden.platform.dao.IEntityDao;

import java.util.Set;

/**
 * A companion object for {@link AttachmentUploader}.
 * 
 * @author TG Team
 *
 */
public interface AttachmentUploaderCo extends IEntityDao<AttachmentUploader> {

    Set<String> ATTACHMENTS_DENYLIST = ImmutableSet.of(
            "application/x-msdownload",
            "application/octet-stream",
            "application/vnd.microsoft.portable-executable",
            "application/x-ms-installer",
            "application/x-elf",
            "application/x-executable",  // Generic executables
            "application/x-php",         // PHP scripts
            "application/x-sh",          // Bash scripts
            "application/x-perl",        // Perl scripts
            "application/x-python",      // Python scripts
            "application/x-python-code",
            "application/x-msdos-program",
            "application/x-bat",
            "application/x-cmd",
            "application/x-csh",
            "application/javascript",
            "application/zip",
            "application/x-zip-compressed",
            "application/x-rar-compressed",
            "application/x-7z-compressed",
            "application/gzip",
            "application/x-tar",
            "application/x-gtar",
            "application/x-bzip2",
            "application/x-iso9660-image",
            "text/x-php",                // Another PHP variant
            "text/x-shellscript",        // Shell scripts
            "text/x-python",             // Python scripts
            "text/x-perl",               // Perl scripts
            "text/javascript"
    );

    /// Extensions of files that are refused whatever their content is, unless application property `attachments.allowlist` permits them explicitly, e.g., by `.rar`.
    ///
    /// The type of a file is determined mainly from its content, but it is the extension that determines which program opens the file.
    ///
    Set<String> ATTACHMENTS_EXTENSIONS_DENYLIST = ImmutableSet.of(
            // Programs, their libraries and installers.
            "exe", "com", "scr", "pif", "cpl", "dll", "ocx", "sys", "drv", "xll", "wll", "gadget",
            "msi", "msp", "mst", "msix", "msixbundle", "appx", "appxbundle", "appinstaller", "application", "appref-ms",
            "jar", "jnlp",
            "app", "pkg", "mpkg",
            "deb", "rpm", "appimage", "run", "snap", "flatpakref",
            "apk",
            // Scripts.
            "bat", "cmd", "ps1", "ps1xml", "ps2", "ps2xml", "psc1", "psc2", "psm1", "psd1", "pssc",
            "vbs", "vbe", "js", "jse", "mjs", "ws", "wsf", "wsh", "wsc", "sct", "hta",
            "sh", "bash", "zsh", "ksh", "csh", "tcsh", "fish",
            "command", "tool", "terminal", "scpt", "applescript",
            "py", "pyw", "pyc", "pyz", "pyzw", "rb", "rbw", "pl", "tcl", "lua", "php", "phtml", "phar",
            // Shortcuts, settings, help and data files that can run programs, or change the settings of a computer.
            "lnk", "url", "scf", "library-ms", "search-ms", "searchconnector-ms", "settingcontent-ms",
            "reg", "inf", "ins", "isp", "msc", "diagcab", "theme", "themepack", "chm", "hlp",
            "slk", "iqy", "oqy", "dqy", "rqy",
            "desktop", "inetloc", "fileloc", "mobileconfig",
            // Disk images, and archives whose files are not inspected.
            "iso", "img", "vhd", "vhdx", "dmg",
            "rar", "7z", "cab", "ace", "arj", "lha", "lzh"
    );


}
