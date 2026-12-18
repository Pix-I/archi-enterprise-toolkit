<?xml version="1.0" encoding="UTF-8"?>
<!--
  Turns config/model/properties/property-propagation.json ($propagations, a URL) into
  property-propagation.xml, which the plugin reads at runtime (Archi Toolbox > Propagate
  properties):

    <propagations>
       <propagation property="access-channel">
          <type name="ApplicationComponent"/>
          <type name="DataObject"/>
          <follow relationship="FlowRelationship" direction="forward"/>
          <follow relationship="ServingRelationship" direction="backward"/>
       </propagation>
    </propagations>

  The JSON file is an array of propagations:
    [ {
        "property": "access-channel",
        "elementTypes": ["application-component", "data-object"],
        "follow": { "flow": "forward", "serving": "backward", "access": "forward" }
    } ]

  "property" is the property passed on (unique, case ignored). "elementTypes" are the
  element types that pass it on and receive it (names, groups or "any"). "follow" maps each
  relationship followed to its direction: "forward" (source to target), "backward" (target
  to source) or "both".

  The input document is ignored. XSLT 3.0: run by Saxon-HE at build time (see pom.xml).
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:err="http://www.w3.org/2005/xqt-errors"
      exclude-result-prefixes="#all">

   <!-- config-error and config-note: how the build stops on, or notes, a configuration problem -->
   <xsl:include href="errors.xsl"/>
   <xsl:output method="xml" encoding="UTF-8" indent="yes"/>

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:param name="propagations" as="xs:string" required="yes"/>

   <xsl:variable name="relationships" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>

   <!-- application-component -> ApplicationComponent -->
   <xsl:function name="Q{urn:local}pascal" as="xs:string">
      <xsl:param name="raw" as="xs:string"/>
      <xsl:sequence select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
   </xsl:function>

   <xsl:template match="/">
      <xsl:variable name="text" as="xs:string">
         <xsl:try select="unparsed-text($propagations, 'UTF-8')">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text">property-propagation.json: the file can't be read as UTF-8 text.</xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:variable name="config" as="item()?">
         <xsl:try select="parse-json($text)">
            <xsl:catch>
               <xsl:call-template name="config-error"><xsl:with-param name="text">property-propagation.json: the file is not valid JSON: <xsl:value-of select="$err:description"/></xsl:with-param></xsl:call-template>
            </xsl:catch>
         </xsl:try>
      </xsl:variable>
      <xsl:if test="not($config instance of array(*))">
         <xsl:call-template name="config-error"><xsl:with-param name="text">property-propagation.json: the file must be an array of propagations: [ { "property": ..., "elementTypes": [...], "follow": { ... } } ].</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:variable name="properties" select="for $p in $config?* return if ($p instance of map(*)) then lower-case(normalize-space(string($p?property))) else ''"/>
      <propagations>
         <xsl:for-each select="$config?*">
            <xsl:variable name="n" select="position()"/>
            <xsl:variable name="where" select="'property-propagation.json: propagation ' || $n"/>
            <xsl:if test="not(. instance of map(*))">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be an object with "property", "elementTypes" and "follow".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:for-each select="map:keys(.)[not(. = ('property', 'elementTypes', 'follow', 'description'))]">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: unknown field "<xsl:value-of select="."/>" (use "property", "elementTypes", "follow" and "description").</xsl:with-param></xsl:call-template>
            </xsl:for-each>
            <xsl:if test="not(.?property instance of xs:string) or normalize-space(.?property) = ''">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "property" must be the property's name, e.g. "access-channel".</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="property" select="normalize-space(.?property)"/>
            <xsl:if test="count($properties[. = lower-case($property)]) gt 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "<xsl:value-of select="$property"/>" is propagated twice; give each property one propagation.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="rawTypes" select="if (.?elementTypes instance of array(*)) then .?elementTypes?* else .?elementTypes"/>
            <xsl:if test="empty($rawTypes) or (some $t in $rawTypes satisfies not($t instance of xs:string))">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "elementTypes" must be an element type or an array of them, e.g. ["application-component", "data-object"].</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="types" as="xs:string*">
               <xsl:for-each select="$rawTypes">
                  <xsl:variable name="raw" select="normalize-space(.)"/>
                  <xsl:variable name="pascal" select="Q{urn:local}pascal($raw)"/>
                  <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
                  <xsl:choose>
                     <xsl:when test="lower-case($raw) = 'any'"><xsl:sequence select="($allElements, 'Grouping')"/></xsl:when>
                     <xsl:when test="$pascal = ($allElements, 'Grouping')"><xsl:sequence select="$pascal"/></xsl:when>
                     <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
                     <xsl:otherwise>
                        <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "<xsl:value-of select="$raw"/>" is not an Archi element type. Use a name such as application-component, a group such as $ApplicationElements$, or "any".</xsl:with-param></xsl:call-template>
                     </xsl:otherwise>
                  </xsl:choose>
               </xsl:for-each>
            </xsl:variable>
            <xsl:if test="not(.?follow instance of map(*)) or map:size(.?follow) = 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "follow" must map relationships to a direction, e.g. { "flow": "forward", "serving": "backward" }.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <propagation property="{$property}">
               <xsl:for-each select="distinct-values($types)">
                  <type name="{.}"/>
               </xsl:for-each>
               <xsl:variable name="follow" select=".?follow"/>
               <xsl:for-each select="map:keys($follow)">
                  <xsl:variable name="raw" select="normalize-space(.)"/>
                  <xsl:variable name="pascal0" select="Q{urn:local}pascal($raw)"/>
                  <xsl:variable name="pascal" select="if (ends-with($pascal0, 'Relationship')) then $pascal0 else $pascal0 || 'Relationship'"/>
                  <xsl:if test="not($pascal = $relationships)">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "follow" has "<xsl:value-of select="$raw"/>", which is not an Archi relationship. Use one of: access, aggregation, assignment, association, composition, flow, influence, realization, serving, specialization, triggering.</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <xsl:variable name="direction" select="lower-case(normalize-space(string($follow(current()))))"/>
                  <xsl:if test="not($direction = ('forward', 'backward', 'both'))">
                     <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/>: "follow" / "<xsl:value-of select="$raw"/>" must be "forward" (source to target), "backward" (target to source) or "both".</xsl:with-param></xsl:call-template>
                  </xsl:if>
                  <follow relationship="{$pascal}" direction="{$direction}"/>
               </xsl:for-each>
            </propagation>
         </xsl:for-each>
      </propagations>
   </xsl:template>
</xsl:stylesheet>
