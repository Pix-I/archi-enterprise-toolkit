<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/properties/incompatible-properties.json ($incompatible, a URL) into
  incompatible-properties.xml, which the plugin reads at runtime:

    <incompatibleProperties>
       <combination number="1" elementTypes="ApplicationComponent" reason="...">
          <property key="Vital" value="global"/>
          <property key="Status"/>
       </combination>
    </incompatibleProperties>

  The JSON file is an array of combinations that must not occur together on one element:
    [
      {
        "elementType": "application-component",
        "properties": [ { "key": "Vital", "value": "global" }, { "key": "Status", "value": "Deleted" } ],
        "reason": "..."
      }
    ]

  elementType takes an Archi element name in PascalCase or kebab-case, or a group
  such as $ApplicationElements$; leave it out to check every element type.
  properties needs at least two entries; leave a "value" out to match any value of
  that key. reason is optional.

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      exclude-result-prefixes="#all"
      xmlns:cfg="urn:pixlabs:archi-enterprise-toolkit:config">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="incompatible" as="xs:string" required="yes"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>

   <xsl:template match="/">
      <xsl:variable name="config" select="cfg:json($incompatible)"/>
      <xsl:if test="not($config instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">incompatible-properties.json: the file must be an array of { "elementType": ..., "properties": [...], "reason": ... } objects.</xsl:with-param></xsl:call-template>
      </xsl:if>

      <incompatibleProperties>
         <xsl:for-each select="$config?*">
            <xsl:variable name="n" select="position()"/>
            <xsl:variable name="where" select="'combination ' || $n"/>
            <xsl:if test="not(. instance of map(*)) or not(.?properties instance of array(*)) or array:size(.?properties) lt 2">
               <xsl:call-template name="config-error"><xsl:with-param name="text">incompatible-properties.json: <xsl:value-of select="$where"/> needs a "properties" array with at least two { "key": ..., "value": ... } entries.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists(.?reason) and not(.?reason instance of xs:string)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">incompatible-properties.json: <xsl:value-of select="$where"/> "reason" must be text.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:if test="exists(.?elementType) and not(.?elementType instance of xs:string)">
               <xsl:call-template name="config-error"><xsl:with-param name="text">incompatible-properties.json: <xsl:value-of select="$where"/> "elementType" must be text.</xsl:with-param></xsl:call-template>
            </xsl:if>

            <xsl:variable name="resolved" as="xs:string*">
               <xsl:choose>
                  <xsl:when test="empty(.?elementType)"><xsl:sequence select="$types"/></xsl:when>
                  <xsl:otherwise>
                     <xsl:variable name="raw" select="normalize-space(.?elementType)"/>
                     <!-- application-component -> ApplicationComponent -->
                     <xsl:variable name="pascal" select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
                     <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
                     <xsl:choose>
                        <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
                        <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
                        <xsl:otherwise>
                           <xsl:call-template name="config-error"><xsl:with-param name="text">incompatible-properties.json: <xsl:value-of select="$where"/> elementType "<xsl:value-of select="$raw"/>" is not an Archi element type. Use a name such as application-component or ApplicationComponent, or a group such as $ApplicationElements$.</xsl:with-param></xsl:call-template>
                        </xsl:otherwise>
                     </xsl:choose>
                  </xsl:otherwise>
               </xsl:choose>
            </xsl:variable>

            <combination number="{$n}" elementTypes="{$resolved}">
               <xsl:if test="exists(.?reason)">
                  <xsl:attribute name="reason" select="normalize-space(.?reason)"/>
               </xsl:if>
               <xsl:for-each select=".?properties?*">
                  <xsl:if test="not(. instance of map(*)) or not(.?key instance of xs:string) or normalize-space(.?key) = ''
                                or (exists(.?value) and not(.?value instance of xs:string))">
                     <xsl:call-template name="config-error"><xsl:with-param name="text">incompatible-properties.json: <xsl:value-of select="$where"/> properties must be { "key": ..., "value": ... } objects with text values ("value" may be left out to match any value).</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <property key="{normalize-space(.?key)}">
                     <xsl:if test="exists(.?value)">
                        <xsl:attribute name="value" select=".?value"/>
                     </xsl:if>
                  </property>
               </xsl:for-each>
            </combination>
         </xsl:for-each>
      </incompatibleProperties>
   </xsl:template>
</xsl:stylesheet>
