<?xml version="1.0" encoding="UTF-8"?>
<!--
  Input:  Archi's own viewpoints.xml (src/archi/viewpoints.xml).
  Output: the same file with the enterprise viewpoints appended.

  The JSON file ($viewpoints, a URL) looks like:
    {
      "prefix": "Enterprise - ",
      "viewpoints": [
        { "name": "Business Overview", "hiddenElements": ["$TechnologyElements$", "Device"] }
      ]
    }

  Each viewpoint is shown as prefix + name. Every element is allowed except the
  hidden ones, which Archi greys out. hiddenElements takes Archi element names
  (e.g. BusinessActor) or a group name (e.g. $TechnologyElements$).
  The viewpoint id is "enterprise_" + the name in lower case, so changing the
  prefix keeps existing diagrams linked to their viewpoint.

  XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>
   <xsl:strip-space elements="*"/>
   <xsl:mode on-no-match="shallow-copy"/>

   <xsl:param name="viewpoints" as="xs:string" required="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:template match="/viewpoints">
      <xsl:variable name="config" select="cfg:json($viewpoints)"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?prefix instance of xs:string)
                    or not($config?viewpoints instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">enterprise-viewpoints.json: the file must be an object with a "prefix" (text) and a "viewpoints" array.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="prefix" select="$config?prefix"/>
      <xsl:variable name="entries" select="$config?viewpoints?*"/>

      <xsl:copy>
         <xsl:apply-templates select="@*|node()"/>

         <xsl:for-each select="$entries">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*))
                          or normalize-space(string(.?name)) = ''
                          or not(.?hiddenElements instance of array(*))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">enterprise-viewpoints.json: viewpoint <xsl:value-of select="$i"/> needs a "name" and a "hiddenElements" array.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(string(.?name))"/>
            <xsl:variable name="id" select="'enterprise_' || replace(lower-case($name), '[^a-z0-9]+', '_')"/>

            <xsl:if test="count($entries[. instance of map(*)][
                  'enterprise_' || replace(lower-case(normalize-space(string(.?name))), '[^a-z0-9]+', '_') = $id]) gt 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text">enterprise-viewpoints.json: more than one viewpoint is named "<xsl:value-of select="$name"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>

            <xsl:variable name="hidden" as="xs:string*">
               <xsl:for-each select=".?hiddenElements?*">
                  <xsl:choose>
                     <xsl:when test=". instance of xs:string and map:contains($groups, .)">
                        <xsl:sequence select="$groups(.)"/>
                     </xsl:when>
                     <xsl:when test=". instance of xs:string and . = $allElements">
                        <xsl:sequence select="."/>
                     </xsl:when>
                     <xsl:otherwise>
                        <xsl:call-template name="config-error"><xsl:with-param name="text">enterprise-viewpoints.json: viewpoint "<xsl:value-of select="$name"/>" hides unknown element "<xsl:value-of select="."/>". Use an Archi element name such as BusinessActor, or one of: <xsl:value-of select="sort(map:keys($groups))" separator=", "/>.</xsl:with-param></xsl:call-template>
                     </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
            </xsl:variable>

            <!-- Archi treats a viewpoint with no concepts as "everything allowed" -->
            <xsl:if test="empty($allElements[not(. = $hidden)])">
               <xsl:call-template name="config-error"><xsl:with-param name="text">enterprise-viewpoints.json: viewpoint "<xsl:value-of select="$name"/>" hides every element.</xsl:with-param></xsl:call-template>
            </xsl:if>

            <viewpoint id="{$id}">
               <name xml:lang="en"><xsl:value-of select="$prefix || $name"/></name>
               <xsl:for-each select="$allElements[not(. = $hidden)]">
                  <concept><xsl:value-of select="."/></concept>
               </xsl:for-each>
            </viewpoint>
         </xsl:for-each>
      </xsl:copy>
   </xsl:template>
</xsl:stylesheet>
