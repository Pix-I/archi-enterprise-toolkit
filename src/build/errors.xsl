<?xml version="1.0" encoding="UTF-8"?>
<!--
  How the build stylesheets stop on a configuration error. Included by every stylesheet the
  build runs (pom.xml); the shared modules they include call it too.

    <xsl:call-template name="config-error">
       <xsl:with-param name="text">frameworks.json: ...</xsl:with-param>
    </xsl:call-template>

  cfg:json(url) reads a configuration file's JSON, stopping the same way on a missing file
  or invalid JSON (naming the file).

  It prints the text in a framed block (easy to spot among the build's lines), then raises
  it as the error itself, so Maven's final [ERROR] line says what is wrong instead of
  "Processing terminated by xsl:message at line ...".
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config"
      exclude-result-prefixes="#all">

   <!--
     A configuration file's JSON (url: its URL). A missing file or invalid JSON is a
     configuration error naming the file and Saxon's reason (line and what was found).
   -->
   <xsl:function name="cfg:json" as="item()?">
      <xsl:param name="url" as="xs:string"/>
      <xsl:variable name="name" select="replace(tokenize($url, '/')[last()], '%20', ' ')"/>
      <xsl:variable name="text" as="xs:string?">
         <xsl:try select="unparsed-text($url, 'UTF-8')">
            <xsl:catch>
               <xsl:call-template name="config-error">
                  <xsl:with-param name="text" select="$name || ': the file can''t be read (' || $url || '). Check it exists and is saved as UTF-8 text.'"/>
               </xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:try select="parse-json($text)">
         <xsl:catch>
            <xsl:call-template name="config-error">
               <xsl:with-param name="text" select="$name || ': the file is not valid JSON: ' || replace($err:description, '\(found ([^)]*)$', '(found $1)')
                     || '. Look for a missing or extra comma, an unclosed quote or bracket, or a comment (JSON has none).'"/>
            </xsl:call-template>
         </xsl:catch>
      </xsl:try>
   </xsl:function>

   <xsl:template name="config-error">
      <xsl:param name="text"/>
      <!-- soft (tunnel): the caller catches the error and turns it into a warning, so no "not
           built" block is printed. A validation rule's mistakes are always caught that way
           (patterns.xsl skips the rule with a warning): their messages, raised in templates or in
           the functions the rule calls (where tunnel parameters don't reach), all name it
           "... (a validation rule)", which counts as soft too, as does "(a view template)" (its
           diagram type is checked in a function). -->
      <xsl:param name="soft" tunnel="yes" as="xs:boolean" select="false()"/>
      <xsl:variable name="message" select="normalize-space(string-join($text, ''))"/>
      <xsl:if test="not($soft or contains($message, ' (a validation rule)') or contains($message, ' (a view template)'))">
         <xsl:message>
================================================================================
CONFIGURATION ERROR: the plugin was not built.

<xsl:value-of select="$message"/>

Fix the configuration file named above (in config/), then build again.
================================================================================</xsl:message>
      </xsl:if>
      <xsl:sequence select="error(QName('urn:pixlabs:archi-enterprise-toolkit', 'ConfigurationError'), 'Configuration error: ' || $message)"/>
   </xsl:template>

   <!-- A warning: a configuration problem the build works around (the plugin is still built, missing something). -->
   <xsl:template name="config-warning">
      <xsl:param name="text"/>
      <xsl:message>
================================================================================
CONFIGURATION WARNING: the plugin is built, but something was left out.

<xsl:value-of select="normalize-space(string-join($text, ''))"/>
================================================================================</xsl:message>
   </xsl:template>

   <!-- A note: something the build skipped or ignored, not an error. -->
   <xsl:template name="config-note">
      <xsl:param name="text"/>
      <xsl:message>Note: <xsl:value-of select="normalize-space(string-join($text, ''))"/></xsl:message>
   </xsl:template>
</xsl:stylesheet>
