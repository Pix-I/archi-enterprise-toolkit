<?xml version="1.0" encoding="UTF-8"?>
<!--
  Copies plugin.xml unchanged, except that it fills the "Useful links" submenu
  with one item per <entry> in the links config file (passed as $links, a URL).
-->
<xsl:stylesheet version="1.0" xmlns:xsl="http://www.w3.org/1999/XSL/Transform">
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <xsl:strip-space elements="*"/>

   <xsl:param name="links"/>
   <xsl:param name="menuId"/>

   <xsl:template match="@*|node()">
      <xsl:copy><xsl:apply-templates select="@*|node()"/></xsl:copy>
   </xsl:template>

   <xsl:template match="menu">
      <xsl:copy>
         <xsl:apply-templates select="@*|node()"/>
         <xsl:if test="@id = $menuId">
         <xsl:for-each select="document($links)/links/entry">
            <xsl:if test="normalize-space(@name) = '' or normalize-space(@link) = ''">
               <xsl:message terminate="yes">useful-links.xml: entry <xsl:value-of select="position()"/> needs both a "name" and a "link".</xsl:message>
            </xsl:if>
            <command
                  commandId="org.eclipse.ui.browser.openBrowser"
                  label="{normalize-space(@name)}"
                  tooltip="{normalize-space(@link)}"
                  style="push">
               <parameter name="url" value="{normalize-space(@link)}"/>
            </command>
         </xsl:for-each>
         </xsl:if>
      </xsl:copy>
   </xsl:template>
</xsl:stylesheet>
