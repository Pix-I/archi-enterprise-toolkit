<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/set-values/vital.json ($vital, a URL) into vital.xml, which the plugin
  reads at runtime:

    <vital propertyName="Vital">
       <type name="ApplicationComponent"/>
       <value name="global" marker="♥" colour="#E0245E"/>
       <value name="scope"/>
    </vital>

  The JSON file:
    {
      "propertyName": "Vital",
      "elementTypes": ["application-component"],
      "values": [ { "name": "global", "marker": "♥", "markerColour": "#E0245E" }, { "name": "scope" } ]
    }

  elementTypes take Archi element names in PascalCase (ApplicationComponent) or
  kebab-case (application-component), or groups such as $ApplicationElements$.
  A value with a "marker" puts that symbol, in markerColour, in the top-right
  corner of the element on views.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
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

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="vital" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($vital)"/>
      <xsl:if test="not($config instance of map(*))
                    or not($config?propertyName instance of xs:string) or normalize-space($config?propertyName) = ''
                    or not($config?elementTypes instance of array(*)) or array:size($config?elementTypes) = 0
                    or not($config?values instance of array(*)) or array:size($config?values) = 0"
            xmlns:array="http://www.w3.org/2005/xpath-functions/array">
         <xsl:call-template name="config-error"><xsl:with-param name="text">vital.json: the file must be an object with a "propertyName" (text), and non-empty "elementTypes" and "values" arrays.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <vital propertyName="{normalize-space($config?propertyName)}">
         <xsl:variable name="resolved" as="xs:string*">
            <xsl:for-each select="$config?elementTypes?*">
               <xsl:variable name="raw" select="normalize-space(string(.))"/>
               <!-- application-component -> ApplicationComponent -->
               <xsl:variable name="pascal" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
               <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
               <xsl:choose>
                  <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
                  <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
                  <xsl:otherwise>
                     <xsl:call-template name="config-error"><xsl:with-param name="text">vital.json: unknown element type "<xsl:value-of select="$raw"/>". Use an Archi element name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:with-param></xsl:call-template>
                  </xsl:otherwise>
               </xsl:choose>
            </xsl:for-each>
         </xsl:variable>
         <xsl:for-each select="distinct-values($resolved)">
            <type name="{.}"/>
         </xsl:for-each>

         <xsl:variable name="values" select="$config?values?*"/>
         <xsl:for-each select="$values">
            <xsl:variable name="i" select="position()"/>
            <xsl:if test="not(. instance of map(*)) or not(.?name instance of xs:string) or normalize-space(.?name) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text">vital.json: value <xsl:value-of select="$i"/> needs a "name" (text).</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="name" select="normalize-space(.?name)"/>
            <xsl:if test="count($values[. instance of map(*)][lower-case(normalize-space(string(.?name))) = lower-case($name)]) gt 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text">vital.json: more than one value is named "<xsl:value-of select="$name"/>".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists(.?marker) and (not(.?marker instance of xs:string) or normalize-space(.?marker) = '')">
               <xsl:call-template name="config-error"><xsl:with-param name="text">vital.json: value "<xsl:value-of select="$name"/>" has an empty "marker".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="colour" select="if (exists(.?markerColour)) then string(.?markerColour) else '#E0245E'"/>
            <xsl:if test="exists(.?marker) and not(matches($colour, '^#[0-9A-Fa-f]{6}$'))">
               <xsl:call-template name="config-error"><xsl:with-param name="text">vital.json: value "<xsl:value-of select="$name"/>" has markerColour "<xsl:value-of select="$colour"/>"; use a hex colour like #E0245E.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <value name="{$name}">
               <xsl:if test="exists(.?marker)">
                  <xsl:attribute name="marker" select="normalize-space(.?marker)"/>
                  <xsl:attribute name="colour" select="upper-case($colour)"/>
               </xsl:if>
            </value>
         </xsl:for-each>
      </vital>
   </xsl:template>
</xsl:stylesheet>
