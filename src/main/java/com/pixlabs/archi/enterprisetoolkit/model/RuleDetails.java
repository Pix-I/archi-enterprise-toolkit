package com.pixlabs.archi.enterprisetoolkit.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import org.eclipse.core.runtime.ILog;
import org.eclipse.jface.resource.JFaceResources;
import org.eclipse.swt.SWT;
import org.eclipse.swt.graphics.Image;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.program.Program;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Link;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.ISharedImages;
import org.eclipse.ui.PlatformUI;

import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.Severity;
import com.pixlabs.archi.enterprisetoolkit.model.ConnectionRules.ValidationRule;

/**
 * The details of one validation rule, as the Validation rules and Validate windows show them:
 * its name, severity, kind, scope and state; what it checks, in a sentence; its fix; a picture
 * of what breaks it (its view or grouping in the patterns model); its documentation; and its
 * links (the rule's own, then the web addresses in its documentation), opened in the browser.
 */
final class RuleDetails {

    private static final Pattern URL = Pattern.compile("(https?://[^\\s<>\"')\\]]+)");

    private final Composite area;
    private final Label name;
    private final Label meta;
    private final Label summary;
    private final Label fix;
    private final TemplateImages.Pane picture;
    private final Label pictureCaption;
    private final Text documentation;
    private final Link links;

    RuleDetails(Composite parent) {
        area = new Composite(parent, SWT.NONE);
        GridLayout layout = new GridLayout(1, false);
        layout.marginWidth = 6;
        area.setLayout(layout);

        name = new Label(area, SWT.WRAP);
        name.setFont(JFaceResources.getFontRegistry().getBold(JFaceResources.DIALOG_FONT));
        name.setLayoutData(wide());
        meta = new Label(area, SWT.WRAP);
        meta.setLayoutData(wide());
        summary = new Label(area, SWT.WRAP);
        summary.setLayoutData(wide());
        fix = new Label(area, SWT.WRAP);
        fix.setLayoutData(wide());

        pictureCaption = new Label(area, SWT.NONE);
        pictureCaption.setText("What breaks the rule (as drawn in the patterns model):");
        pictureCaption.setLayoutData(wide());
        picture = new TemplateImages.Pane(area);
        GridData pictureData = new GridData(SWT.FILL, SWT.FILL, true, true);
        pictureData.heightHint = 170;
        pictureData.minimumHeight = 90;
        picture.control().setLayoutData(pictureData);

        documentation = new Text(area, SWT.BORDER | SWT.MULTI | SWT.WRAP | SWT.V_SCROLL | SWT.READ_ONLY);
        GridData docData = new GridData(SWT.FILL, SWT.FILL, true, false);
        docData.heightHint = 80;
        documentation.setLayoutData(docData);

        links = new Link(area, SWT.WRAP);
        links.setLayoutData(wide());
        links.addListener(SWT.Selection, e -> open(e.text));

        show(null);
    }

    private static GridData wide() {
        GridData data = new GridData(SWT.FILL, SWT.TOP, true, false);
        data.widthHint = 300;
        return data;
    }

    Composite control() {
        return area;
    }

    /** Shows the rule, or a hint when it is null. */
    void show(ValidationRule rule) {
        if(rule == null) {
            name.setText("Select a rule to see what it checks.");
            meta.setText("");
            summary.setText("");
            fix.setText("");
            documentation.setText("");
            links.setText("");
            picture.show(null, null, "");
            area.layout(true, true);
            return;
        }
        ConnectionRules.Info info = rule.info();
        name.setText(info.name());
        meta.setText(info.severity().label() + "  ·  " + info.kind().label() + " rule  ·  " + info.scope()
                + "  ·  " + (info.active() ? "Active: checked by Validate" : "Inactive: not checked"));
        summary.setText("Checks: " + rule.summary());
        fix.setText(rule.fix() == null ? "No automatic fix: fix it by hand." : rule.fix().describe());
        documentation.setText(info.documentation().isBlank() ? "(No documentation: in the patterns model, write it in the rule's view or grouping documentation.)"
                : info.documentation());
        links.setText(linksText(info));
        picture.show(info, () -> Patterns.root(info), "No picture: the rule's view is not in the plugin's patterns model.");
        area.layout(true, true);
    }

    /** The rule's links, then the addresses in its documentation, as Link text. */
    static String linksText(ConnectionRules.Info info) {
        Map<String, String> all = new LinkedHashMap<>();
        for(ConnectionRules.WebLink link : info.links()) {
            all.putIfAbsent(link.url(), link.label());
        }
        Matcher matcher = URL.matcher(info.documentation());
        while(matcher.find()) {
            String url = matcher.group(1).replaceAll("[.,;:]+$", "");
            all.putIfAbsent(url, url);
        }
        if(all.isEmpty()) {
            return "";
        }
        List<String> anchors = new ArrayList<>();
        all.forEach((url, label) -> anchors.add("<a href=\"" + url.replace("\"", "%22") + "\">" + label.replace("&", "&&").replace("<", "") + "</a>"));
        return "Learn more: " + String.join("   ", anchors);
    }

    /** Opens the web address in Archi's browser setting (or the system's). */
    static void open(String url) {
        try {
            com.archimatetool.editor.utils.HTMLUtils.openLinkInBrowser(url);
        }
        catch(Exception | LinkageError ex) {
            if(!Program.launch(url)) {
                ILog.of(RuleDetails.class).warn("Could not open " + url + ": " + ex.getMessage());
            }
        }
    }

    /** The 16-pixel icon of a severity. */
    static Image icon(Severity severity) {
        ISharedImages images = PlatformUI.getWorkbench().getSharedImages();
        return images.getImage(switch(severity) {
            case ERROR -> ISharedImages.IMG_OBJS_ERROR_TSK;
            case WARNING -> ISharedImages.IMG_OBJS_WARN_TSK;
            case INFO -> ISharedImages.IMG_OBJS_INFO_TSK;
        });
    }
}
