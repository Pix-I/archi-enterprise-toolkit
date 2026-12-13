<?xml version="1.0" encoding="UTF-8"?>
<!--
  Archi element types and relationships as written in the JSON configs: f:elementTypes
  (a type, a group such as $BusinessElements$, "any", or an array of them), f:elementType
  (one type), f:relationships and f:relationship. Each stops the build with a message
  naming $where when a value is wrong.

  Included by rules.xsl and generate.xsl.
-->
<xsl:stylesheet version="3.0"
      xmlns:xsl="http://www.w3.org/1999/XSL/Transform"
      xmlns:xs="http://www.w3.org/2001/XMLSchema"
      xmlns:map="http://www.w3.org/2005/xpath-functions/map"
      xmlns:array="http://www.w3.org/2005/xpath-functions/array"
      xmlns:f="urn:local"
      exclude-result-prefixes="#all">

   <!-- $groups and $allElements: Archi's element names -->
   <xsl:include href="archi-elements.xsl"/>

   <xsl:variable name="types" select="($allElements, 'Grouping', 'Junction')"/>
   <xsl:variable name="relationships" select="('AccessRelationship', 'AggregationRelationship', 'AssignmentRelationship',
         'AssociationRelationship', 'CompositionRelationship', 'FlowRelationship', 'InfluenceRelationship',
         'RealizationRelationship', 'ServingRelationship', 'SpecializationRelationship', 'TriggeringRelationship')"/>

   <!-- application-component -> ApplicationComponent -->
   <xsl:function name="f:pascal" as="xs:string">
      <xsl:param name="raw" as="xs:string"/>
      <xsl:sequence select="string-join(for $part in tokenize($raw, '-') return upper-case(substring($part, 1, 1)) || substring($part, 2))"/>
   </xsl:function>

   <!-- elementType / targetElementType: one type or group, "any", or an array of them -->
   <xsl:function name="f:elementTypes" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:choose>
         <xsl:when test="$value instance of array(*)">
            <xsl:if test="array:size($value) = 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> is an empty array.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:sequence select="distinct-values(for $v in $value?* return f:elementTypeOrGroup($v, $where))"/>
         </xsl:when>
         <xsl:otherwise>
            <xsl:sequence select="f:elementTypeOrGroup($value, $where)"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <xsl:function name="f:elementTypeOrGroup" as="xs:string*">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="group" select="if (starts-with($raw, '$')) then $raw else '$' || $pascal || '$'"/>
      <xsl:choose>
         <xsl:when test="$raw = ''">
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> is missing (text).</xsl:with-param></xsl:call-template>
         </xsl:when>
         <xsl:when test="lower-case($raw) = 'any'"><xsl:sequence select="$types"/></xsl:when>
         <xsl:when test="$pascal = $types"><xsl:sequence select="$pascal"/></xsl:when>
         <xsl:when test="map:contains($groups, $group)"><xsl:sequence select="$groups($group)"/></xsl:when>
         <xsl:otherwise>
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi element type. Use a name such as application-component or ApplicationComponent, a group such as $ApplicationElements$, or "any".</xsl:with-param></xsl:call-template>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <xsl:function name="f:relationship" as="xs:string">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:variable name="full" select="if (ends-with($pascal, 'Relationship')) then $pascal else $pascal || 'Relationship'"/>
      <xsl:choose>
         <xsl:when test="$full = $relationships"><xsl:sequence select="$full"/></xsl:when>
         <xsl:otherwise>
            <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" is not an Archi relationship. Use "any" or one of: <xsl:value-of select="for $r in $relationships return lower-case(replace(substring-before($r, 'Relationship'), '([a-z])([A-Z])', '$1-$2')) || '-relationship'" separator=", "/>.</xsl:with-param></xsl:call-template>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- connectionType: one relationship, an array of them, "any", or { "except": [...] } -->
   <xsl:function name="f:relationships" as="xs:string+">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:choose>
         <xsl:when test="$value instance of xs:string and lower-case(normalize-space($value)) = 'any'">
            <xsl:sequence select="$relationships"/>
         </xsl:when>
         <xsl:when test="$value instance of map(*)">
            <xsl:if test="not(map:keys($value) = 'except') or count(map:keys($value)) ne 1">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> as an object must be { "except": [ ... ] }.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:variable name="left" select="$relationships[not(. = f:relationships($value?except, $where || ' except'))]"/>
            <xsl:if test="empty($left)">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> excepts every relationship.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:sequence select="$left"/>
         </xsl:when>
         <xsl:when test="$value instance of array(*)">
            <xsl:if test="array:size($value) = 0">
               <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> is an empty array.</xsl:with-param></xsl:call-template>
            </xsl:if>
            <xsl:sequence select="distinct-values(for $v in $value?* return f:relationship($v, $where))"/>
         </xsl:when>
         <xsl:otherwise>
            <xsl:sequence select="f:relationship($value, $where)"/>
         </xsl:otherwise>
      </xsl:choose>
   </xsl:function>

   <!-- One element type, not a group (the type of an object to create) -->
   <xsl:function name="f:elementType" as="xs:string">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:variable name="raw" select="if ($value instance of xs:string) then normalize-space($value) else ''"/>
      <xsl:variable name="pascal" select="f:pascal($raw)"/>
      <xsl:if test="not($pascal = $allElements)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> "<xsl:value-of select="$raw"/>" must be one Archi element type, such as application-service.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:sequence select="$pascal"/>
   </xsl:function>

   <!-- Text, or nothing; with required, not empty -->
   <xsl:function name="f:text" as="xs:string?">
      <xsl:param name="value"/>
      <xsl:param name="where" as="xs:string"/>
      <xsl:param name="required" as="xs:boolean"/>
      <xsl:if test="exists($value) and not($value instance of xs:string)">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> must be text.</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:if test="$required and normalize-space(string($value)) = ''">
         <xsl:call-template name="config-error"><xsl:with-param name="text"><xsl:value-of select="$where"/> is missing (text).</xsl:with-param></xsl:call-template>
      </xsl:if>
      <xsl:sequence select="if (exists($value)) then string($value) else ()"/>
   </xsl:function>
</xsl:stylesheet>
