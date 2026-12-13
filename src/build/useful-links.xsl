<?xml version="1.0" encoding="UTF-8"?>
<!--
  Copies plugin.xml unchanged, except that it fills the "Useful links" submenu
  with one item per entry in the JSON links file (passed as $links, a URL).

  The JSON file is an array of objects, each with a "name" and a "link":
    [ { "name": "...", "link": "https://..." } ]

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>
   <xsl:strip-space elements="*"/>
   <xsl:mode on-no-match="shallow-copy"/>

   <xsl:param name="links" as="xs:string" required="yes"/>
   <xsl:param name="menuId" as="xs:string" required="yes"/>

   <xsl:template match="menu[@id = $menuId]">
      <xsl:variable name="entries" select="cfg:json($links)"/>
      <xsl:if test="not($entries instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">useful-links.json: the file must contain a JSON array of entries.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:copy>
         <xsl:apply-templates select="@*|node()"/>
         <xsl:for-each select="$entries?*">
            <xsl:variable name="name" select="if (. instance of map(*)) then normalize-space(string(.?name)) else ''"/>
            <xsl:variable name="link" select="if (. instance of map(*)) then normalize-space(string(.?link)) else ''"/>
            <xsl:if test="$name = '' or $link = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text">useful-links.json: entry <xsl:value-of select="position()"/> needs both a "name" and a "link".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <command
                  commandId="org.eclipse.ui.browser.openBrowser"
                  label="{$name}"
                  tooltip="{$link}"
                  style="push">
               <parameter name="url" value="{$link}"/>
            </command>
         </xsl:for-each>
      </xsl:copy>
   </xsl:template>
</xsl:stylesheet>
